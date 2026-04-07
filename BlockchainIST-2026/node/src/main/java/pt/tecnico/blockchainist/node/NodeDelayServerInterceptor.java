package pt.tecnico.blockchainist.node;

import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;

public class NodeDelayServerInterceptor implements ServerInterceptor {

    static final Metadata.Key<String> NODE_DELAY_HEADER_KEY =
        Metadata.Key.of("node_delay_seconds", Metadata.ASCII_STRING_MARSHALLER);

    static final Context.Key<Integer> NODE_DELAY_CONTEXT_KEY = Context.key("node_delay_seconds");

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call,
            final Metadata requestHeaders,
            ServerCallHandler<ReqT, RespT> next) {

        String delayHeader = requestHeaders.get(NODE_DELAY_HEADER_KEY);

        if (delayHeader == null) {
            return next.startCall(call, requestHeaders);
        }

        final int delaySeconds;
        try {
            delaySeconds = Integer.parseInt(delayHeader);
        } catch (NumberFormatException e) {
            call.close(Status.INVALID_ARGUMENT.withDescription("Invalid node delay header"), new Metadata());
            return new ServerCall.Listener<ReqT>() { };
        }

        if (delaySeconds < 0) {
            call.close(Status.INVALID_ARGUMENT.withDescription("Node delay cannot be negative"), new Metadata());
            return new ServerCall.Listener<ReqT>() { };
        }

        Context context = Context.current().withValue(NODE_DELAY_CONTEXT_KEY, delaySeconds);
        return Contexts.interceptCall(context, call, requestHeaders, next);
    }
}