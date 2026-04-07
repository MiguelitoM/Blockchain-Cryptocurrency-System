package pt.tecnico.blockchainist.sequencer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import pt.tecnico.blockchainist.common.Translator;
import pt.tecnico.blockchainist.common.domain.BlockDomain;
import pt.tecnico.blockchainist.common.domain.TransactionDomain;
import pt.tecnico.blockchainist.contract.BroadcastRequest;
import pt.tecnico.blockchainist.contract.BroadcastResponse;
import pt.tecnico.blockchainist.contract.DeliverBlockRequest;
import pt.tecnico.blockchainist.contract.DeliverBlockResponse;
import pt.tecnico.blockchainist.contract.DeliverTransactionRequest;
import pt.tecnico.blockchainist.contract.DeliverTransactionResponse;
import pt.tecnico.blockchainist.contract.SequencerServiceGrpc;
import pt.tecnico.blockchainist.contract.Transaction;

public class SequencerServiceImpl extends SequencerServiceGrpc.SequencerServiceImplBase {

    int n;
    int t;

    public SequencerServiceImpl(int n, int t) {
        this.n = n;
        this.t = t;
        if (t > 0) {
            this.blockTimeoutThread = new BlockTimeoutThread();
            this.blockTimeoutThread.start();
        }
    }

    private static final boolean DEBUG_FLAG = (System.getProperty("debug") != null);

	private static void debug(String debugMessage) {
		if (DEBUG_FLAG)
			System.err.println(debugMessage);
	}

    private final AtomicLong transactionCounter = new AtomicLong(0);
    private final List<TransactionDomain> transactions = new ArrayList<>();
    private final List<BlockDomain> blocks = new ArrayList<>();
    private final List<TransactionDomain> pendingTransactions = new ArrayList<>();

    private final Object lock = new Object();

    private boolean timerActive = false;
    private BlockTimeoutThread blockTimeoutThread;

    private class BlockTimeoutThread extends Thread {
        @Override
        public void run() {
            while (true) {
                // No transactions to process, wait until notified
                synchronized (lock) {
                    while (!timerActive) {
                        try {
                            lock.wait();
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                }

                try {
                    Thread.sleep(t * 1000L);
                } catch (InterruptedException e) {
                    return;
                }

                synchronized (lock) {
                    if (timerActive) {
                        flushPendingTransactionsLocked();
                    }
                }
            }
        }
    }

    private void flushPendingTransactionsLocked() {
        BlockDomain block = new BlockDomain(blocks.size(), new ArrayList<>(pendingTransactions));

        blocks.add(block);
        lock.notifyAll();
        pendingTransactions.clear();

        timerActive = false;

        debug("[DEBUG] Created new block: " + block);
    }

    private boolean checkDoubleTransaction(TransactionDomain transaction){
        return Stream.concat(transactions.stream(), pendingTransactions.stream())
                .anyMatch(item -> item.getId().equals(transaction.getId()));
    }

    @Override
    public void broadcast(BroadcastRequest request, StreamObserver<BroadcastResponse> responseObserver) {
        try {
            debug("[DEBUG] Received broadcast request from node: " + request);

            Transaction transactionProto = request.getTransaction();
            if (transactionProto == null){
                debug("[DEBUG] Invalid Argument: transaction");
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("Invalid Argument: transaction")
                        .asRuntimeException());
                return;
            }
            TransactionDomain transaction = Translator.translate(transactionProto);

            int transactionNumber;

            synchronized (lock) {
                if (!checkDoubleTransaction(transaction)){

                    transactionNumber = (int) transactionCounter.getAndIncrement();
                    
                        transactions.add(transaction);
                        pendingTransactions.add(transaction);
                        
                        // First transaction
                        if (pendingTransactions.size() == 1 && t > 0) {
                            timerActive = true;
                            lock.notifyAll(); // start timeout
                        }
                        
                        if (pendingTransactions.size() >= n) {
                            flushPendingTransactionsLocked();
                        }
                } else {
                    debug("[DEBUG] Double transaction detected");
                    transactionNumber = 0;
                }
            }
                
            BroadcastResponse response = BroadcastResponse.newBuilder()
                .setSequenceNumber(transactionNumber)
                .build();

            debug("[DEBUG] Sending broadcast response to node: " + response);
            responseObserver.onNext(response);
            responseObserver.onCompleted();

        } catch (Exception e) {
            debug("[DEBUG] Error in broadcast: " + e.getMessage());
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    @Override
    public void deliverBlock(DeliverBlockRequest request, StreamObserver<DeliverBlockResponse> responseObserver) {
        try {
            int blockNumber = request.getBlockNumber();
            debug("[DEBUG] DeliverBlock request for block: " + blockNumber);

                BlockDomain block;
            if (blockNumber < 0) {
                    responseObserver.onError(Status.NOT_FOUND
                            .withDescription("Block " + blockNumber + " not found")
                            .asRuntimeException());
                    return;
            }

            synchronized (lock) {
                while (blockNumber >= blocks.size()) {
                    debug("[DEBUG] Waiting for block " + blockNumber);
                    lock.wait();
                }
                block = blocks.get(blockNumber);
            }

            DeliverBlockResponse response = DeliverBlockResponse.newBuilder()
                    .setBlock(Translator.translate(block))
                    .build();
            
            debug("[DEBUG] Delivering block: " + block);
            responseObserver.onNext(response);
            responseObserver.onCompleted();

        } catch (Exception e) {
            debug("[DEBUG] Error in deliverBlock: " + e.getMessage());
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    // To be removed?
    @Override
    public void deliverTransaction(DeliverTransactionRequest request, StreamObserver<DeliverTransactionResponse> responseObserver) {
        try {
            debug("[DEBUG] Received deliverTransaction request from node: " + request);
            TransactionDomain transaction = transactions.get(request.getSequenceNumber());

            DeliverTransactionResponse response = DeliverTransactionResponse.newBuilder()
                .setTransaction(Translator.translate(transaction))
                .build();
                
            debug("[DEBUG] Sending deliverTransaction response to node: " + response);
            responseObserver.onNext(response);
            responseObserver.onCompleted();

        } catch (Exception e) {
            debug("[DEBUG] Error in deliverTransaction: " + e.getMessage());
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException());
        }
    }
}