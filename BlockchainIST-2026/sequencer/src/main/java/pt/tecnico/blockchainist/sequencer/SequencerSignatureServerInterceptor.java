package pt.tecnico.blockchainist.sequencer;

import java.security.PrivateKey;

import io.grpc.ForwardingServerCall;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import pt.tecnico.blockchainist.common.CryptoUtils;
import pt.tecnico.blockchainist.contract.DeliverBlockResponse;

public class SequencerSignatureServerInterceptor implements ServerInterceptor {

    private static final Metadata.Key<byte[]> SIGNATURE_KEY =
        Metadata.Key.of("signature-bin", Metadata.BINARY_BYTE_MARSHALLER);

    private final PrivateKey privateKey;

    public SequencerSignatureServerInterceptor() {
        try {
            this.privateKey = CryptoUtils.loadPrivateKey("Seq.priv");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load sequencer private key", e);
        }
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call,
            Metadata headers,
            ServerCallHandler<ReqT, RespT> next) {

        ForwardingServerCall.SimpleForwardingServerCall<ReqT, RespT> signingCall =
            new ForwardingServerCall.SimpleForwardingServerCall<>(call) {

                private byte[] responseSignature;

                @Override
                public void sendMessage(RespT message) {
                    if (message instanceof DeliverBlockResponse) {
                        DeliverBlockResponse response = (DeliverBlockResponse) message;
                        try {
                            responseSignature = CryptoUtils.sign(privateKey, response.toByteArray());
                        } catch (Exception e) {
                            throw new IllegalStateException("Failed to sign DeliverBlockResponse", e);
                        }
                    }
                    super.sendMessage(message);
                }

                @Override
                public void close(Status status, Metadata trailers) {
                    Metadata outTrailers = (trailers == null) ? new Metadata() : trailers;
                    if (responseSignature != null) {
                        outTrailers.put(SIGNATURE_KEY, responseSignature);
                    }
                    super.close(status, outTrailers);
                }
            };

        return next.startCall(signingCall, headers);
    }
}