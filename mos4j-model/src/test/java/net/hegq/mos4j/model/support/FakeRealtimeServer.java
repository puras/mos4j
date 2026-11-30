package net.hegq.mos4j.model.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 假实时服务端（测试基座）：手写 WebSocket 握手与帧编解码。
 *
 * <p><b>为什么手写而不是用现成的库</b>：JDK 只有 WebSocket <b>客户端</b>
 * （{@code java.net.http.WebSocket}），没有服务端；引第三方库会破依赖纪律。
 * 手写服务端还能顺手守「客户端真的按协议发帧」——分片、掩码、长度编码写错都会当场露馅。
 *
 * <p><b>用 JDK 自带的东西</b>：{@code ServerSocket} + 虚拟线程，不引入任何测试框架依赖。
 */
public final class FakeRealtimeServer implements AutoCloseable {

    /** WebSocket 握手魔数（RFC 6455）。 */
    private static final String MAGIC = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

    private final ServerSocket serverSocket;
    private final BlockingQueue<String> receivedText = new LinkedBlockingQueue<>();
    private final BlockingQueue<byte[]> receivedBinary = new LinkedBlockingQueue<>();
    private final Thread acceptor;
    private volatile Socket client;
    private volatile OutputStream out;
    private volatile String requestUri = "";

    public FakeRealtimeServer() throws IOException {
        serverSocket = new ServerSocket();
        serverSocket.bind(new InetSocketAddress("127.0.0.1", 0));
        acceptor = Thread.ofVirtual().name("fake-realtime-server").start(this::acceptLoop);
    }

    /** WebSocket 地址（形如 {@code ws://127.0.0.1:PORT/v1/realtime}）。 */
    public String url(String path) {
        return "ws://127.0.0.1:" + serverSocket.getLocalPort() + path;
    }

    /** 端口。 */
    public int port() {
        return serverSocket.getLocalPort();
    }

    private void acceptLoop() {
        try (Socket socket = serverSocket.accept()) {
            client = socket;
            InputStream in = socket.getInputStream();
            out = socket.getOutputStream();
            handshake(in, out);
            readFrames(in);
        } catch (IOException ignored) {
            // 服务端被关掉时正常退出。
        }
    }

    /** 握手：回 {@code 101 Switching Protocols}。 */
    private void handshake(InputStream in, OutputStream out) throws IOException {
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        int consecutive = 0;
        while (consecutive < 4) {
            int b = in.read();
            if (b < 0) {
                throw new IOException("握手期间连接被断开");
            }
            header.write(b);
            if (b == '\r' || b == '\n') {
                consecutive++;
            } else {
                consecutive = 0;
            }
        }
        String text = header.toString(StandardCharsets.ISO_8859_1);
        int firstLineEnd = text.indexOf("\r\n");
        String requestLine = firstLineEnd < 0 ? text : text.substring(0, firstLineEnd);
        String[] requestParts = requestLine.split(" ");
        requestUri = requestParts.length >= 2 ? requestParts[1] : requestLine;
        String key = null;
        for (String line : text.split("\r\n")) {
            if (line.toLowerCase(java.util.Locale.ROOT).startsWith("sec-websocket-key:")) {
                key = line.substring(line.indexOf(':') + 1).trim();
            }
        }
        if (key == null) {
            throw new IOException("握手没有 Sec-WebSocket-Key");
        }
        String accept = Base64.getEncoder()
                .encodeToString(sha1(key + MAGIC));
        String response = "HTTP/1.1 101 Switching Protocols\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n";
        out.write(response.getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
    }

    /** 读帧循环（客户端发来的帧都是掩码的）。 */
    private void readFrames(InputStream in) throws IOException {
        while (true) {
            int first = in.read();
            if (first < 0) {
                return;
            }
            int opcode = first & 0x0F;
            int second = in.read();
            if (second < 0) {
                return;
            }
            boolean masked = (second & 0x80) != 0;
            long length = second & 0x7F;
            if (length == 126) {
                length = ((long) in.read() << 8) | in.read();
            } else if (length == 127) {
                length = 0;
                for (int i = 0; i < 8; i++) {
                    length = (length << 8) | in.read();
                }
            }
            byte[] mask = masked ? in.readNBytes(4) : new byte[0];
            byte[] payload = in.readNBytes((int) length);
            if (masked) {
                for (int i = 0; i < payload.length; i++) {
                    payload[i] = (byte) (payload[i] ^ mask[i % 4]);
                }
            }
            if (opcode == 0x8) {
                return;
            }
            if (opcode == 0x1) {
                receivedText.offer(new String(payload, StandardCharsets.UTF_8));
            } else if (opcode == 0x2) {
                receivedBinary.offer(payload);
            }
        }
    }

    /** 给客户端发一个文本帧。 */
    public void sendText(String payload) throws IOException {
        writeFrame(0x1, payload.getBytes(StandardCharsets.UTF_8));
    }

    /** 给客户端发一个二进制帧。 */
    public void sendBinary(byte[] payload) throws IOException {
        writeFrame(0x2, payload);
    }

    /** 写一帧（服务端 → 客户端不加掩码）。 */
    private void writeFrame(int opcode, byte[] payload) throws IOException {
        OutputStream stream = out;
        if (stream == null) {
            throw new IOException("客户端还没连上");
        }
        synchronized (stream) {
            stream.write(0x80 | opcode);
            int length = payload.length;
            if (length < 126) {
                stream.write(length);
            } else if (length <= 0xFFFF) {
                stream.write(126);
                stream.write((length >> 8) & 0xFF);
                stream.write(length & 0xFF);
            } else {
                stream.write(127);
                for (int i = 7; i >= 0; i--) {
                    stream.write((int) (((long) length >> (8 * i)) & 0xFF));
                }
            }
            stream.write(payload);
            stream.flush();
        }
    }

    /** 等客户端发来的下一个文本帧。 */
    public String nextText(Duration timeout) throws InterruptedException {
        return receivedText.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    /** 等客户端发来的下一个二进制帧。 */
    public byte[] nextBinary(Duration timeout) throws InterruptedException {
        return receivedBinary.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    /** 已收到的文本帧（快照）。 */
    public java.util.List<String> receivedTexts() {
        return java.util.List.copyOf(receivedText);
    }

    /** 握手请求的 URI（含查询串——模型名就走这里）。 */
    public String requestUri() {
        return requestUri;
    }

    @Override
    public void close() {
        try {
            serverSocket.close();
        } catch (IOException ignored) {
            // 关不掉就算了。
        }
        Socket socket = client;
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // 同上。
            }
        }
        acceptor.interrupt();
    }

    /** SHA-1（握手要用）。 */
    private static byte[] sha1(String value) {
        try {
            return MessageDigest.getInstance("SHA-1").digest(value.getBytes(StandardCharsets.ISO_8859_1));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK 里没有 SHA-1？", e);
        }
    }
}
