package pt.tecnico.blockchainist.sequencer;

import io.grpc.BindableService;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.ServerInterceptors;

public class SequencerMain {
    public static void main(String[] args) throws Exception {

        if (args.length < 1) {
            System.err.println("Argument(s) missing!");
            printUsage();
            return;
        }

        int port = Integer.parseInt(args[0]);
        int N = 4;
        int T = 5;

        if (args.length >= 2) {
            N = Integer.parseInt(args[1]);
        }

        if (args.length >= 3) {
            N = Integer.parseInt(args[1]);
            T = Integer.parseInt(args[2]);
        }

        final BindableService impl = new SequencerServiceImpl(N, T);

        // Start the server
        Server server = ServerBuilder.forPort(port)
            .addService(ServerInterceptors.intercept(impl, new SequencerSignatureServerInterceptor()))
            .build();
        server.start();
        System.out.println("Sequencer server started on port " + port);

        // Do not exit the main thread. Wait until server is terminated
        server.awaitTermination();
    }

    private static void printUsage() {
        System.err.println("Usage: mvn exec:java -Dexec.args=\"<port>\" [<N>] [<T>]");
    }
}
