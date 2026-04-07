package pt.tecnico.blockchainist.client.grpc;

import java.security.PrivateKey;
import java.util.List;
import java.util.concurrent.TimeUnit;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import io.grpc.stub.MetadataUtils;
import pt.tecnico.blockchainist.common.Translator;
import pt.tecnico.blockchainist.common.domain.BlockDomain;
import pt.tecnico.blockchainist.common.domain.GetBlockchainStateRequestDomain;
import pt.tecnico.blockchainist.common.domain.ReadBalanceRequestDomain;
import pt.tecnico.blockchainist.common.domain.operation.CreateWalletRequestDomain;
import pt.tecnico.blockchainist.common.domain.operation.DeleteWalletRequestDomain;
import pt.tecnico.blockchainist.common.domain.operation.TransferRequestDomain;
import pt.tecnico.blockchainist.contract.CreateWalletRequest;
import pt.tecnico.blockchainist.contract.CreateWalletResponse;
import pt.tecnico.blockchainist.contract.DeleteWalletRequest;
import pt.tecnico.blockchainist.contract.DeleteWalletResponse;
import pt.tecnico.blockchainist.contract.GetBlockchainStateRequest;
import pt.tecnico.blockchainist.contract.GetBlockchainStateResponse;
import pt.tecnico.blockchainist.contract.NodeServiceGrpc;
import pt.tecnico.blockchainist.contract.ReadBalanceRequest;
import pt.tecnico.blockchainist.contract.ReadBalanceResponse;
import pt.tecnico.blockchainist.contract.TransferRequest;
import pt.tecnico.blockchainist.contract.TransferResponse;
import pt.tecnico.blockchainist.common.CryptoUtils;

public class ClientNodeService {

    private static final boolean DEBUG_FLAG = (System.getProperty("debug") != null);
    private static final Metadata.Key<String> NODE_DELAY_HEADER_KEY =
        Metadata.Key.of("node_delay_seconds", Metadata.ASCII_STRING_MARSHALLER);
    static final Metadata.Key<byte[]> SIGNATURE_KEY =
        Metadata.Key.of("signature-bin", Metadata.BINARY_BYTE_MARSHALLER);

	private static void debug(String debugMessage) {
		if (DEBUG_FLAG)
			System.err.println(debugMessage);
	}

    private final String organization;
    private final ManagedChannel channel;
    private final NodeServiceGrpc.NodeServiceBlockingStub stub;
    private final NodeServiceGrpc.NodeServiceStub nonBlockingStub;

    private static final int TIMEOUT_SECONDS = 20;

    public ClientNodeService(String host, int port, String organization) {
        this.organization = organization;
        final String target = host + ":" + port;
        this.channel = ManagedChannelBuilder.forTarget(target).usePlaintext().build();
        this.stub = NodeServiceGrpc.newBlockingStub(channel);
        this.nonBlockingStub = NodeServiceGrpc.newStub(channel);
    }

    public String getOrganization() {
        return organization;
    }

    private Metadata buildSignedMetadata(String signerId, byte[] payload) throws Exception {
        PrivateKey privateKey = CryptoUtils.loadPrivateKey(signerId + ".priv");
        byte[] signature = CryptoUtils.sign(privateKey, payload);

        Metadata metadata = new Metadata();
        metadata.put(SIGNATURE_KEY, signature);
        return metadata;
    }

    private NodeServiceGrpc.NodeServiceBlockingStub blockingStubWithDelayAndSignature(
            int nodeDelay, String signerId, byte[] payload) throws Exception {

        Metadata metadata = new Metadata();
        metadata.put(NODE_DELAY_HEADER_KEY, Integer.toString(nodeDelay));

        Metadata signedMetadata = buildSignedMetadata(signerId, payload);
        metadata.put(SIGNATURE_KEY, signedMetadata.get(SIGNATURE_KEY));

        return stub
            .withDeadlineAfter(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(metadata));
    }

    private NodeServiceGrpc.NodeServiceStub nonBlockingStubWithDelayAndSignature(
            int nodeDelay, String signerId, byte[] payload) throws Exception {

        Metadata metadata = new Metadata();
        metadata.put(NODE_DELAY_HEADER_KEY, Integer.toString(nodeDelay));

        Metadata signedMetadata = buildSignedMetadata(signerId, payload);
        metadata.put(SIGNATURE_KEY, signedMetadata.get(SIGNATURE_KEY));

        return nonBlockingStub
            .withDeadlineAfter(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(metadata));
    }

    public void handleErrorCreate(Status status) {
        switch(status.getCode()){
            case INVALID_ARGUMENT:
                debug("[ERROR] Invalid arguments: " + status.getDescription());
                break;
            case INTERNAL:
                debug("[ERROR] Server error: " + status.getDescription());
                break;
            default:
                debug("[ERROR] " + status.getDescription());
        }
    }

    private boolean shouldRetry(Status status) {
        return status.getCode() == Status.Code.UNAVAILABLE
            || status.getCode() == Status.Code.DEADLINE_EXCEEDED;
    }

    public void createWalletAsync(String userId, String walletId, long commandNumber, int nodeDelay, String uuid, Runnable onRetry) {
        CreateWalletRequest request = Translator.translate(new CreateWalletRequestDomain(uuid, userId, walletId));

        debug("[DEBUG] Sending createWallet request to node [" + organization + "]: " + request);

        try {
            nonBlockingStubWithDelayAndSignature(nodeDelay, userId, request.toByteArray())
                .createWallet(request, new StreamObserver<CreateWalletResponse>() {
                    @Override
                    public void onNext(CreateWalletResponse r) {
                        debug("[DEBUG] Received createWallet response from node [" + organization + "]");
                        System.out.println("OK " + commandNumber);
                    }

                    @Override
                    public void onError(Throwable t) {
                        Status status = Status.fromThrowable(t);
                        if (shouldRetry(status)) {
                            debug("[DEBUG] Node [" + getOrganization() + "] create failed, requesting another node");
                            onRetry.run();
                        } else {
                            handleErrorCreate(status);
                        }
                    }

                    @Override
                    public void onCompleted() {
                    }
                });
        } catch (Exception e) {
            debug("[ERROR] Failed to sign createWallet request: " + e.getMessage());
            System.out.println("ERROR cannot sign createWallet request");
        }
    }

    public void createWalletSync(String userId, String walletId, long commandNumber, int nodeDelay, String uuid, Runnable onRetry) {
        CreateWalletRequest request = Translator.translate(new CreateWalletRequestDomain(uuid, userId, walletId));

        debug("[DEBUG] Sending createWallet request to node [" + organization + "]: " + request);

        try {
            blockingStubWithDelayAndSignature(nodeDelay, userId, request.toByteArray())
                .createWallet(request);

            debug("[DEBUG] Received createWallet response from node [" + organization + "]");
            System.out.println("OK " + commandNumber);

        } catch (StatusRuntimeException e) {
            if (shouldRetry(e.getStatus())) {
                debug("[DEBUG] Node [" + getOrganization() + "] create failed, requesting another node");
                onRetry.run();
            } else {
                handleErrorCreate(e.getStatus());
            }
        } catch (Exception e) {
            debug("[ERROR] Failed to sign createWallet request: " + e.getMessage());
            System.out.println("ERROR cannot sign createWallet request");
        }
    }

    private void handleErrorDelete(Status status) {
        switch(status.getCode()){
            case INVALID_ARGUMENT:
                debug("[ERROR] Invalid arguments: " + status.getDescription());
                break;
            case NOT_FOUND:
                debug("[ERROR] Could not find user or wallet: " + status.getDescription());
                break;
            case INTERNAL:
                debug("[ERROR] Server error: " + status.getDescription());
                break;
            default:
                debug("[ERROR] " + status.getDescription());
        }
    }

    public void deleteWalletAsync(String userId, String walletId, long commandNumber, int nodeDelay, String uuid, Runnable onRetry) {
        DeleteWalletRequest request = Translator.translate(new DeleteWalletRequestDomain(uuid, userId, walletId));

        debug("[DEBUG] Sending deleteWallet request to node [" + organization + "]: " + request);

        try {
            nonBlockingStubWithDelayAndSignature(nodeDelay, userId, request.toByteArray())
                .deleteWallet(request, new StreamObserver<DeleteWalletResponse>(){
                    @Override
                    public void onNext(DeleteWalletResponse r) {
                        debug("[DEBUG] Received deleteWallet response from node [" + organization + "]");
                        System.out.println("OK " + commandNumber);
                    }

                    @Override
                    public void onError(Throwable t) {
                        Status status = Status.fromThrowable(t);
                        if (shouldRetry(status)) {
                            debug("[DEBUG] Node [" + getOrganization() + "] delete failed, requesting another node");
                            onRetry.run();
                        } else handleErrorDelete(status);
                    }

                    @Override
                    public void onCompleted() {
                    }
                });
        } catch (Exception e) {
            debug("[ERROR] Failed to sign deleteWallet request: " + e.getMessage());
            System.out.println("ERROR cannot sign deleteWallet request");
        }
    }

    public void deleteWalletSync(String userId, String walletId, long commandNumber, int nodeDelay, String uuid, Runnable onRetry) {
        DeleteWalletRequest request = Translator.translate(new DeleteWalletRequestDomain(uuid, userId, walletId));

        debug("[DEBUG] Sending deleteWallet request to node [" + organization + "]: " + request);

        try {
            blockingStubWithDelayAndSignature(nodeDelay, userId, request.toByteArray())
                .deleteWallet(request);

            debug("[DEBUG] Received deleteWallet response from node [" + organization + "]");
            System.out.println("OK " + commandNumber);

        } catch (StatusRuntimeException e) {
            if (shouldRetry(e.getStatus())) {
                debug("[DEBUG] Node [" + getOrganization() + "] delete failed, requesting another node");
                onRetry.run();
            } else handleErrorDelete(e.getStatus());
        } catch (Exception e) {
            debug("[ERROR] Failed to sign deleteWallet request: " + e.getMessage());
            System.out.println("ERROR cannot sign deleteWallet request");
        }
    }

    private void handleErrorTransfer(Status status) {
        switch(status.getCode()){
            case INVALID_ARGUMENT:
                debug("[ERROR] Invalid arguments: " + status.getDescription());
                break;
            case NOT_FOUND:
                debug("[ERROR] Could not find user or wallet: " + status.getDescription());
                break;
            case INTERNAL:
                debug("[ERROR] Server error: " + status.getDescription());
                break;
            default:
                debug("[ERROR] " + status.getDescription());
        }
    }

    public void transferAsync(String userId, String srcWalletId, String dstWalletId, long value, long commandNumber, int nodeDelay, String uuid, Runnable onRetry) {
        TransferRequest request = Translator.translate(new TransferRequestDomain(uuid, userId, srcWalletId, dstWalletId, value));

        debug("[DEBUG] Sending transfer request to node [" + organization + "]: " + request);

        try {
            nonBlockingStubWithDelayAndSignature(nodeDelay, userId, request.toByteArray())
                .transfer(request, new StreamObserver<TransferResponse>(){
                    @Override
                    public void onNext(TransferResponse r) {
                        debug("[DEBUG] Received transfer response from node [" + organization + "]");
                        System.out.println("OK " + commandNumber);
                    }

                    @Override
                    public void onError(Throwable t) {
                        Status status = Status.fromThrowable(t);
                        if (shouldRetry(status)) {
                            debug("[DEBUG] Node [" + getOrganization() + "] transfer failed, requesting another node");
                            onRetry.run();
                        } else handleErrorTransfer(status);
                    }

                    @Override
                    public void onCompleted() {
                    }
                });
        } catch (Exception e) {
            debug("[ERROR] Failed to sign transfer request: " + e.getMessage());
            System.out.println("ERROR cannot sign transfer request");
        }
    }

    public void transferSync(String userId, String srcWalletId, String dstWalletId, long value, long commandNumber, int nodeDelay, String uuid, Runnable onRetry) {
        TransferRequest request = Translator.translate(new TransferRequestDomain(uuid, userId, srcWalletId, dstWalletId, value));

        debug("[DEBUG] Sending transfer request to node [" + organization + "]: " + request);

        try {
            blockingStubWithDelayAndSignature(nodeDelay, userId, request.toByteArray())
                .transfer(request);

            debug("[DEBUG] Received transfer response from node [" + organization + "]");
            System.out.println("OK " + commandNumber);

        } catch (StatusRuntimeException e) {
            if (shouldRetry(e.getStatus())) {
                debug("[DEBUG] Node [" + getOrganization() + "] transfer failed, requesting another node");
                onRetry.run();
            } else handleErrorTransfer(e.getStatus());
        } catch (Exception e) {
            debug("[ERROR] Failed to sign transfer request: " + e.getMessage());
            System.out.println("ERROR cannot sign transfer request");
        }
    }

    private void handleErrorBalance(Status status) {
        switch(status.getCode()){
            case INVALID_ARGUMENT:
                debug("[ERROR] Invalid arguments: " + status.getDescription());
                break;
            case NOT_FOUND:
                debug("[ERROR] Could not find wallet: " + status.getDescription());
                break;
            case INTERNAL:
                debug("[ERROR] Server error: " + status.getDescription());
                break;
            default:
                debug("[ERROR] " + status.getDescription());
        }
    }

    public void readBalanceAsync(String walletId, long commandNumber, int nodeDelay, Runnable onRetry) {
        ReadBalanceRequest request = Translator.translate(new ReadBalanceRequestDomain(walletId));

        debug("[DEBUG] Sending readBalance request to node [" + organization + "]: " + request);

        nonBlockingStubWithDelay(nodeDelay).readBalance(request, new StreamObserver<ReadBalanceResponse>() {
            @Override
            public void onNext(ReadBalanceResponse r) {
                debug("[DEBUG] Received readBalance response from node [" + organization + "]");
                System.out.println("OK " + commandNumber);
                System.out.println(r.getBalance());
            }

            @Override
            public void onError(Throwable t) {
                Status status = Status.fromThrowable(t);
                if (shouldRetry(status)) {
                    debug("[DEBUG] Node [" + getOrganization() + "] readBalance failed, requesting another node");
                    onRetry.run();
                } else handleErrorBalance(status);
            }

            @Override
            public void onCompleted() {
            }
        });
    }

    public void readBalanceSync(String walletId, long commandNumber, int nodeDelay, Runnable onRetry) {
        ReadBalanceRequest request = Translator.translate(new ReadBalanceRequestDomain(walletId));

        debug("[DEBUG] Sending readBalance request to node [" + organization + "]: " + request);
        try {
            ReadBalanceResponse response = blockingStubWithDelay(nodeDelay).readBalance(request);
            debug("[DEBUG] Received readBalance response from node [" + organization + "]: " + response);
            System.out.println("OK " + commandNumber);
            System.out.println(response.getBalance());
        } catch (StatusRuntimeException e) {
            if (shouldRetry(e.getStatus())) {
                debug("[DEBUG] Node [" + getOrganization() + "] readBalance failed, requesting another node");
                onRetry.run();
            } else handleErrorBalance(e.getStatus());
        }
    }

    private NodeServiceGrpc.NodeServiceBlockingStub blockingStubWithDelay(int nodeDelay) {
        Metadata metadata = new Metadata();
        metadata.put(NODE_DELAY_HEADER_KEY, Integer.toString(nodeDelay));

        return stub
            .withDeadlineAfter(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(metadata));
    }

    private NodeServiceGrpc.NodeServiceStub nonBlockingStubWithDelay(int nodeDelay) {
        Metadata metadata = new Metadata();
        metadata.put(NODE_DELAY_HEADER_KEY, Integer.toString(nodeDelay));

        return nonBlockingStub
            .withDeadlineAfter(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(metadata));
    }

    public List<BlockDomain> getBlockchainState() {
        GetBlockchainStateRequest request = Translator.translate(new GetBlockchainStateRequestDomain());

        debug("[DEBUG] Sending getBlockchainState request to node [" + organization + "]");
        GetBlockchainStateResponse response = stub.getBlockchainState(request);
        debug("[DEBUG] Received getBlockchainState response from node [" + organization + "]: " + response);
        return response.getBlocksList().stream().map(Translator::translate).toList();
    }

    public void shutdown() {
        channel.shutdown();
    }
}
