import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

public class MockInternalServers {
    private HttpServer intranetServer;
    private HttpServer hrServer;

    public boolean toggleIntranet() throws IOException {
        if (intranetServer != null) {
            intranetServer.stop(0);
            intranetServer = null;
            return false;
        }
        intranetServer = startSimpleServer(8081, "/intranet", 200, "Cong thong tin noi bo OK");
        return true;
    }

    public boolean toggleHr500() throws IOException {
        if (hrServer != null) {
            hrServer.stop(0);
            hrServer = null;
            return false;
        }
        hrServer = startSimpleServer(8082, "/hr", 500, "Loi noi bo he thong nhan su (500)");
        return true;
    }

    public void stopAll() {
        if (intranetServer != null) {
            intranetServer.stop(0);
            intranetServer = null;
        }
        if (hrServer != null) {
            hrServer.stop(0);
            hrServer = null;
        }
    }

    private HttpServer startSimpleServer(int port, String path, int status, String bodyText)
            throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        byte[] bytes = bodyText.getBytes(StandardCharsets.UTF_8);
        server.createContext(path, exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        return server;
    }
}
