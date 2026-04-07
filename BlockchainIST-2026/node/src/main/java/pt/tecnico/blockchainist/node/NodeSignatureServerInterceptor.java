package pt.tecnico.blockchainist.node;

import io.grpc.*;

public class NodeSignatureServerInterceptor implements ServerInterceptor {

    static final Metadata.Key<byte[]> SIGNATURE_KEY =
        Metadata.Key.of("signature-bin", Metadata.BINARY_BYTE_MARSHALLER);

    static final Context.Key<byte[]> SIGNATURE_CONTEXT_KEY =
        Context.key("signature");

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call,
            Metadata requestHeaders,
            ServerCallHandler<ReqT, RespT> next) {

        byte[] signature = requestHeaders.get(SIGNATURE_KEY);

        Context context = Context.current()
            .withValue(SIGNATURE_CONTEXT_KEY, signature);

        return Contexts.interceptCall(context, call, requestHeaders, next);
    }
}