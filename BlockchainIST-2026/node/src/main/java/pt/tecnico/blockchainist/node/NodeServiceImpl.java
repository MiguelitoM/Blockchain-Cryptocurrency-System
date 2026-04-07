package pt.tecnico.blockchainist.node;

import java.security.PublicKey;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import io.grpc.stub.StreamObserver;
import pt.tecnico.blockchainist.common.CryptoUtils;
import pt.tecnico.blockchainist.common.Translator;
import pt.tecnico.blockchainist.common.domain.BlockDomain;
import pt.tecnico.blockchainist.common.domain.ReadBalanceRequestDomain;
import pt.tecnico.blockchainist.common.domain.TransactionDomain;
import pt.tecnico.blockchainist.contract.Block;
import pt.tecnico.blockchainist.contract.BroadcastRequest;
import pt.tecnico.blockchainist.contract.CreateWalletRequest;
import pt.tecnico.blockchainist.contract.CreateWalletResponse;
import pt.tecnico.blockchainist.contract.DeleteWalletRequest;
import pt.tecnico.blockchainist.contract.DeleteWalletResponse;
import pt.tecnico.blockchainist.contract.DeliverBlockRequest;
import pt.tecnico.blockchainist.contract.DeliverBlockResponse;
import pt.tecnico.blockchainist.contract.GetBlockchainStateRequest;
import pt.tecnico.blockchainist.contract.GetBlockchainStateResponse;
import pt.tecnico.blockchainist.contract.NodeServiceGrpc;
import pt.tecnico.blockchainist.contract.ReadBalanceRequest;
import pt.tecnico.blockchainist.contract.ReadBalanceResponse;
import pt.tecnico.blockchainist.contract.SequencerServiceGrpc;
import pt.tecnico.blockchainist.contract.TransferRequest;
import pt.tecnico.blockchainist.contract.TransferResponse;
import pt.tecnico.blockchainist.node.domain.NodeState;

public class NodeServiceImpl extends NodeServiceGrpc.NodeServiceImplBase {

    private static final boolean DEBUG_FLAG = (System.getProperty("debug") != null);

	private static void debug(String debugMessage) {
		if (DEBUG_FLAG)
			System.err.println(debugMessage);
	}

    private NodeState state = new NodeState();

    private final String organization;
    private final ManagedChannel sequencerChannel;
    private final SequencerServiceGrpc.SequencerServiceBlockingStub sequencer;
    private int nextToDeliver = 0;
    private final Map<String, Exception> transactionErrors = new HashMap<>();
    private final Set<String> completedTransactions = new HashSet<>();
    private final Set<String> pendingValidTransactions = Collections.synchronizedSet(new HashSet<>());
    private final Object transactionResultsLock = new Object();
    private final PublicKey sequencerPublicKey;

    public static final Metadata.Key<byte[]> SIGNATURE_KEY =
        Metadata.Key.of("signature-bin", Metadata.BINARY_BYTE_MARSHALLER);

    public NodeServiceImpl(String organization, String sequencerTarget) throws Exception{
        this.organization = organization;

        this.sequencerChannel = ManagedChannelBuilder.forTarget(sequencerTarget)
            .usePlaintext()
            .build();

        this.sequencer = SequencerServiceGrpc.newBlockingStub(sequencerChannel);
        this.sequencerPublicKey = CryptoUtils.loadPublicKey("seq/Seq.pub");

        Thread deliveryThread = new Thread(() -> deliverBlocks());
        deliveryThread.setDaemon(true);
        deliveryThread.start();
        try {
            Thread.sleep(3000);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    private void verifyClientSignature(String expectedUserId, byte[] payload) throws Exception {
        byte[] signature = NodeSignatureServerInterceptor.SIGNATURE_CONTEXT_KEY.get();

        if (signature == null || signature.length == 0) {
            throw new SecurityException("Missing digital signature");
        }

        PublicKey publicKey = CryptoUtils.loadPublicKey(expectedUserId + ".pub");

        if (!CryptoUtils.verify(publicKey, payload, signature)) {
            throw new SecurityException("Invalid digital signature");
        }
    }

    private void verifySequencerSignature(byte[] payload, byte[] signature) throws Exception {
        if (signature == null) {
            debug("[DEBUG] Received block without signature.");
            throw new SecurityException("Missing digital signature");
        }

        if (!CryptoUtils.verify(sequencerPublicKey, payload, signature)) {
            debug("[DEBUG] Received block with invalid signature.");
            throw new SecurityException("Invalid digital signature");
        }
    }

    private void deliverBlocks() {
        // create stub that intercepts metadata
        AtomicReference<Metadata> trailingMetadata = new AtomicReference<>();
        SequencerServiceGrpc.SequencerServiceBlockingStub stubWithCapture =
            sequencer.withInterceptors(
                MetadataUtils.newCaptureMetadataInterceptor(
                    new AtomicReference<>(), trailingMetadata)
            );
        while (true) {
            try {
                // request and get response
                DeliverBlockRequest req = DeliverBlockRequest.newBuilder().setBlockNumber(nextToDeliver).build();
                DeliverBlockResponse resp = stubWithCapture.deliverBlock(req);

                // verify signature
                byte[] signature = trailingMetadata.get().get(SIGNATURE_KEY);
                verifySequencerSignature(resp.toByteArray(), signature);

                // apply block and move on to the next one
                debug("[DEBUG] Received block " + nextToDeliver + " from sequencer");
                applyBlock(Translator.translate(resp.getBlock()));
                nextToDeliver++;
            } catch (StatusRuntimeException e) {
                debug("[DEBUG] Error delivering block: " + e.getStatus());
                break;
            } catch (Exception e) {
                debug("[DEBUG] Unexpected error delivering block: " + e.getMessage());
                break;
            }
        }
    }

    private void applyBlock(BlockDomain block) {
        for (TransactionDomain tx : block.getTransactions()) {
            String id = tx.getId();
            if (pendingValidTransactions.remove(id)) {
                continue;
            }
            try {
                state.applyTransaction(tx);
                registerResult(id, null);
            } catch (Exception e) {
                registerResult(id, e);
            }
        }
        this.state.addBlock(block);
    }

    private void waitForResult(String txId) throws Exception {
        synchronized (transactionResultsLock) {
            while (!completedTransactions.contains(txId)) {
                transactionResultsLock.wait();
            }

            completedTransactions.remove(txId);
            Exception error = transactionErrors.remove(txId);

            if (error != null) {
                throw error;
            }
        }
    }

    private void registerResult(String txId, Exception error) {
        synchronized (transactionResultsLock) {
            completedTransactions.add(txId);

            if (error != null) {
                transactionErrors.put(txId, error);
            }
            transactionResultsLock.notifyAll();
        }
    }

    private synchronized void submitTransaction(TransactionDomain tx) {
        BroadcastRequest bReq = BroadcastRequest.newBuilder()
                .setTransaction(Translator.translate(tx))
                .build();

        debug("[DEBUG] Sending transaction to sequencer: " + bReq);
        int seq = sequencer.broadcast(bReq).getSequenceNumber();
        debug("[DEBUG] Received sequence number from sequencer: " + seq);
    }

    private void applyRequestDelay() throws InterruptedException {
        Integer delaySeconds = NodeDelayServerInterceptor.NODE_DELAY_CONTEXT_KEY.get();
        if (delaySeconds == null || delaySeconds == 0) {
            return;
        }

        debug("[DEBUG] Delaying request execution by " + delaySeconds + " second(s)");
        // Convert seconds to milliseconds
        Thread.sleep(delaySeconds * 1000L);
    }

    private <T> boolean checkUserOrganization(String userId, StreamObserver<T> responseObserver) {
        if (!state.isUserFromOrganization(userId, this.organization)) {
            responseObserver.onError(Status.PERMISSION_DENIED
                    .withDescription("User " + userId + " does not belong to organization " + this.organization)
                    .asRuntimeException());
            return false;
        }
        return true;
    }

    @Override
	public void createWallet(CreateWalletRequest request, StreamObserver<CreateWalletResponse> responseObserver) {
        try {
            debug("[DEBUG] Received createWallet request from client: " + request);
            applyRequestDelay();

            if (!checkUserOrganization(request.getUserId(), responseObserver)) {
                return;
            }

            verifyClientSignature(request.getUserId(), request.toByteArray());

            String txId = request.getId();
            TransactionDomain tx = new TransactionDomain(txId, Translator.translate(request));
            submitTransaction(tx);
            waitForResult(txId);

            debug("[DEBUG] Sending createWallet response to client");
            responseObserver.onNext(CreateWalletResponse.getDefaultInstance());
            responseObserver.onCompleted();

        } catch (SecurityException e) {
            debug("[DEBUG] Invalid signature in createWallet: " + e.getMessage());
            responseObserver.onError(
                Status.PERMISSION_DENIED.withDescription(e.getMessage()).asRuntimeException());
        } catch (StatusRuntimeException e) {
            debug("[DEBUG] gRPC error in createWallet: " + e.getMessage());
            responseObserver.onError(
                Status.UNAVAILABLE.withDescription(e.getMessage()).asRuntimeException());
        } catch (IllegalArgumentException e) {
            debug("[DEBUG] Invalid Argument in createWallet: " + e.getMessage());
            responseObserver.onError(Status.ALREADY_EXISTS.withDescription(e.getMessage()).asRuntimeException());
        } catch (Exception e) {
            debug("[DEBUG] Error in createWallet: " + e.getMessage());
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
	}

    @Override
	public void deleteWallet(DeleteWalletRequest request, StreamObserver<DeleteWalletResponse> responseObserver) {
        try {
            debug("[DEBUG] Received deleteWallet request from client: " + request);
            applyRequestDelay();

            if (!checkUserOrganization(request.getUserId(), responseObserver)) {
                return;
            }

            verifyClientSignature(request.getUserId(), request.toByteArray());

            String txId = request.getId();
            TransactionDomain tx = new TransactionDomain(txId, Translator.translate(request));
            submitTransaction(tx);
            waitForResult(txId);

            debug("[DEBUG] Sending deleteWallet response to client");
            responseObserver.onNext(DeleteWalletResponse.getDefaultInstance());
            responseObserver.onCompleted();

        } catch (SecurityException e) {
            debug("[DEBUG] Invalid signature in deleteWallet: " + e.getMessage());
            responseObserver.onError(
                Status.PERMISSION_DENIED.withDescription(e.getMessage()).asRuntimeException());
        } catch (StatusRuntimeException e) {
            debug("[DEBUG] gRPC error in deleteWallet: " + e.getMessage());
            responseObserver.onError(
                Status.UNAVAILABLE.withDescription(e.getMessage()).asRuntimeException());
        } catch (IllegalArgumentException e) {
            debug("[DEBUG] Invalid Argument in deleteWallet: " + e.getMessage());
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException());
        } catch (Exception e) {
            debug("[DEBUG] Error in deleteWallet: " + e.getMessage());
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
	}

    @Override
	public void transfer(TransferRequest request, StreamObserver<TransferResponse> responseObserver) {
        try {
            debug("[DEBUG] Received transfer request from client: " + request);
            applyRequestDelay();

            String srcUserId = request.getSrcUserId();
            if (!checkUserOrganization(srcUserId, responseObserver)) {
                return;
            }

            verifyClientSignature(srcUserId, request.toByteArray());

            String txId = request.getId();
            TransactionDomain tx = new TransactionDomain(txId, Translator.translate(request));

            boolean validTransaction = false;

            try {
                synchronized (state) {
                    state.applyTransaction(tx);
                    pendingValidTransactions.add(txId);
                    validTransaction = true;
                }
            } catch (Exception e) {
                debug("[DEBUG] Transfer " + txId + " impossible right now. Waiting for Sequencer block...");
            }

            submitTransaction(tx);
            if (validTransaction) {
                debug("[DEBUG] Sending immediate transfer response to client");
                responseObserver.onNext(TransferResponse.getDefaultInstance());
                responseObserver.onCompleted();
            } else {
                waitForResult(txId);
                debug("[DEBUG] Transfer resolved by incoming block. Sending response to client.");
                responseObserver.onNext(TransferResponse.getDefaultInstance());
                responseObserver.onCompleted();
            }

        } catch (SecurityException e) {
            debug("[DEBUG] Invalid signature in transfer: " + e.getMessage());
            responseObserver.onError(
                Status.PERMISSION_DENIED.withDescription(e.getMessage()).asRuntimeException());
        } catch (StatusRuntimeException e) {
            debug("[DEBUG] gRPC error in transfer: " + e.getMessage());
            responseObserver.onError(
                Status.UNAVAILABLE.withDescription(e.getMessage()).asRuntimeException());
        } catch (NoSuchElementException e) {
            debug("[DEBUG] Not found in transfer: " + e.getMessage());
            responseObserver.onError(
                Status.NOT_FOUND.withDescription(e.getMessage()).asRuntimeException());
        } catch (IllegalArgumentException e) {
            debug("[DEBUG] Invalid argument in transfer: " + e.getMessage());
            responseObserver.onError(
                Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException());
        } catch (Exception e) {
            debug("[DEBUG] Unexpected error in transfer: " + e.getMessage());
            responseObserver.onError(
                Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
	}

    @Override
    public void readBalance(ReadBalanceRequest request, StreamObserver<ReadBalanceResponse> responseObserver) {
        try {
            debug("[DEBUG] Received readBalance request from client: " + request);
            applyRequestDelay();
            ReadBalanceRequestDomain domainRequest = Translator.translate(request);
            long balance = state.readBalance(domainRequest.getWalletId());
            ReadBalanceResponse response = ReadBalanceResponse.newBuilder().setBalance(balance).build();
            debug("[DEBUG] Sending readBalance response to client: " + response);
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (IllegalArgumentException e){
            debug("[DEBUG] Invalid Argument in readBalance: " + e.getMessage());
            responseObserver.onError(Status.NOT_FOUND.withDescription(e.getMessage()).asRuntimeException());
        } catch (Exception e) {
            debug("[DEBUG] Error in readBalance: " + e.getMessage());
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    @Override
    public void getBlockchainState(GetBlockchainStateRequest request, StreamObserver<GetBlockchainStateResponse> responseObserver) {
        try {
            debug("[DEBUG] Received getBlockchainState request from client: " + request);
            applyRequestDelay();
            Translator.translate(request);
            List<Block> protoBlocks = new ArrayList<>();

            for (BlockDomain domainBlock : state.getBlockchainState()) {
                protoBlocks.add(Translator.translate(domainBlock));
            }

            GetBlockchainStateResponse resp = GetBlockchainStateResponse.newBuilder()
                .addAllBlocks(protoBlocks)
                .build();
            debug("[DEBUG] Sending getBlockchainState response to client: " + resp);
            responseObserver.onNext(resp);
            responseObserver.onCompleted();
        } catch (Exception e) {
            debug("[DEBUG] Error in getBlockchainState: " + e.getMessage());
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }

}
