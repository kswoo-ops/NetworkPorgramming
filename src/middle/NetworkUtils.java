package middle;

import javax.swing.SwingUtilities;
import java.io.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class NetworkUtils {
    private NetworkUtils() {}

    // 동시에 여러 메시지 보낼 때 겹치지 않게 처리
    static void send(ObjectOutputStream out, Object message) throws IOException {
        synchronized (out) {
            out.writeObject(message);
            out.flush();
            out.reset();
        }
    }

    // 화면 넘어가면 이전 화면에서 메시지 안 받도록 함
    static void receive(ObjectInputStream in, BooleanSupplier running,
                        Consumer<Object> handler, Runnable onError, String threadName) {
        new Thread(() -> {
            try {
                Object message;
                while (running.getAsBoolean() && (message = in.readObject()) != null) {
                    if (!running.getAsBoolean()) break;
                    handler.accept(message);
                }
            } catch (Exception e) {
                if (!running.getAsBoolean()) return;
                e.printStackTrace();
                SwingUtilities.invokeLater(() -> {
                    if (running.getAsBoolean()) onError.run();
                });
            }
        }, threadName).start();
    }
}
