package pt.tecnico.blockchainist.node;

import io.grpc.BindableService;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.ServerInterceptors;

public class NodeMain {
    public static void main(String[] args) throws Exception {

        if (args.length < 3) {
            System.err.println("Argument(s) missing!");
            System.err.printf("Usage: port organization sequencerHost:sequencerPort\n");
            return;
        }

        int port = Integer.parseInt(args[0]);
        String organization = args[1];
        String sequencerTarget = args[2];

        System.out.println("Organization: " + organization);
        System.out.println("Sequencer target: " + sequencerTarget);

        
        final BindableService impl = new NodeServiceImpl(organization, sequencerTarget);

        // Start the server
        Server server = ServerBuilder.forPort(port)
            .addService(ServerInterceptors.intercept(impl,
                new NodeDelayServerInterceptor(),
                new NodeSignatureServerInterceptor()))
            .build();
        server.start();
        System.out.println("Node server started on port " + port);

        // Do not exit the main thread. Wait until server is terminated
        server.awaitTermination();
    }
}