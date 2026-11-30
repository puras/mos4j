package net.hegq.mos4j.model.realtime;

import net.hegq.mos4j.core.CancellationToken;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 基于 JDK {@code java.net.http.WebSocket} 的实时传输（框架缺省实现）。
 *
 * <p><b>为什么用 JDK 自带的</b>：依赖纪律（不引第三方 WebSocket 库）+
 * JDK 的 WebSocket 客户端已经够用（握手、掩码、分片都不用自己写）。
 * 宿主要换（代理、埋点、mTLS）就实现 {@link RealtimeTransport} 换掉它。
 *
 * <p><b>线程模型</b>：JDK 的 WebSocket 客户端是异步的；这里用一个队列把「收到的帧」
 * 交给调用方，调用方拿到的是阻塞语义（{@link RealtimeConnection#receive(Duration)} 带超时）——
 * 实时会话的宿主代码通常就是「一个线程读、一个线程写」。
 *
 * <p><b>取消</b>：令牌触发时 {@code abort()} 掉底层 socket（真断开，不是只置标志）。
 */
public final class JdkWebSocketTransport implements RealtimeTransport {

    private final HttpClient client;

    /** 用缺省 HttpClient（连接超时 10s）。 */
    public JdkWebSocketTransport() {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    /**
     * @param client JDK HttpClient（宿主可注入自定义实例以复用连接池）
     */
    public JdkWebSocketTransport(HttpClient client) {
        this.client = client;
    }

    @Override
    public RealtimeConnection connect(URI endpoint, Map<String, String> headers, Duration timeout,
                                       CancellationToken token) throws IOException {
        if (endpoint == null) {
            throw new IllegalArgumentException("llm: 实时连接要有地址");
        }
        CancellationToken effective = token == null ? CancellationToken.none() : token;
        effective.throwIfCancelled();
        JdkRealtimeConnection connection = new JdkRealtimeConnection();
        WebSocket.Builder builder = client.newWebSocketBuilder();
        if (headers != null) {
            headers.forEach(builder::header);
        }
        CompletableFuture<WebSocket> handshake = builder.buildAsync(endpoint, connection);
        // 取消：握手期间取消 → 放弃握手。
        var registration = effective.onCancel(() -> handshake.cancel(true));
        WebSocket socket;
        try {
            socket = timeout == null
                    ? handshake.join()
                    : handshake.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            throw new IOException("实时连接握手失败: " + endpoint, e.getCause());
        } catch (TimeoutException e) {
            handshake.cancel(true);
            throw new IOException("实时连接握手超时: " + endpoint, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            handshake.cancel(true);
            throw new IOException("实时连接握手被中断", e);
        } finally {
            registration.close();
        }
        effective.throwIfCancelled();
        connection.attach(socket, effective);
        return connection;
    }

    /** 一条基于 JDK WebSocket 的连接（同时是帧收集器）。 */
    private static final class JdkRealtimeConnection implements RealtimeConnection, WebSocket.Listener {

        /** 连接结束的信号（队列里不能放 null，所以用哨兵）。 */
        private static final Object CLOSED = new Object();

        private final BlockingQueue<Object> inbox = new LinkedBlockingQueue<>();
        private final StringBuilder textBuffer = new StringBuilder();
        private final ByteArrayOutputStream binaryBuffer = new ByteArrayOutputStream();
        private volatile WebSocket socket;
        private volatile CancellationToken.Registration cancelRegistration;
        private volatile boolean open = true;

        /** 握手完成后把 socket 交进来（帧可能已经在路上）。 */
        void attach(WebSocket socket, CancellationToken token) {
            this.socket = socket;
            // 取消：令牌触发 → 真的断开（abort 是最干脆的断法）。
            this.cancelRegistration = token.onCancel(this::abort);
        }

        // ------------------------------------------------------------ 发送

        @Override
        public void sendText(String payload) throws IOException {
            send(true, payload.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public void sendBinary(byte[] payload) throws IOException {
            send(false, payload);
        }

        private void send(boolean text, byte[] payload) throws IOException {
            WebSocket target = socket;
            if (!open || target == null) {
                throw new IOException("实时连接已关闭");
            }
            CompletableFuture<WebSocket> future = text
                    ? target.sendText(new String(payload, StandardCharsets.UTF_8), true)
                    : target.sendBinary(ByteBuffer.wrap(payload), true);
            try {
                future.join();
            } catch (java.util.concurrent.CompletionException e) {
                open = false;
                throw new IOException("实时连接发送失败", e.getCause());
            }
        }

        // ------------------------------------------------------------ 接收

        @Override
        public RealtimeFrame receive(Duration timeout) throws IOException {
            Object item;
            try {
                item = timeout == null
                        ? inbox.take()
                        : inbox.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("实时连接读取被中断", e);
            }
            if (item == null || item == CLOSED) {
                return null;
            }
            return (RealtimeFrame) item;
        }

        @Override
        public boolean isOpen() {
            WebSocket target = socket;
            return open && target != null && !target.isOutputClosed();
        }

        @Override
        public void close() {
            if (!open) {
                return;
            }
            open = false;
            CancellationToken.Registration registration = cancelRegistration;
            if (registration != null) {
                registration.close();
            }
            WebSocket target = socket;
            if (target != null) {
                try {
                    // 先礼貌地发 close 帧（最多等 500ms），再强断。
                    target.sendClose(WebSocket.NORMAL_CLOSURE, "bye").get(500, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException | TimeoutException | RuntimeException ignored) {
                    // 关不掉就强断（下面统一做）。
                }
            }
            abort();
        }

        /** 真的断掉底层 socket。 */
        private void abort() {
            open = false;
            WebSocket target = socket;
            if (target != null) {
                try {
                    target.abort();
                } catch (RuntimeException ignored) {
                    // 已经断了就算了。
                }
            }
            // 放一个结束信号：阻塞在 take() 上的线程能醒来（receive 返回 null = 会话结束）。
            inbox.offer(CLOSED);
        }

        // ------------------------------------------------------------ 帧收集

        @Override
        public void onOpen(WebSocket webSocket) {
            this.socket = webSocket;
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            textBuffer.append(data);
            if (last) {
                inbox.offer(new RealtimeFrame.Text(textBuffer.toString()));
                textBuffer.setLength(0);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
            byte[] bytes = new byte[data.remaining()];
            data.get(bytes);
            binaryBuffer.write(bytes, 0, bytes.length);
            if (last) {
                inbox.offer(new RealtimeFrame.Binary(binaryBuffer.toByteArray()));
                binaryBuffer.reset();
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPing(WebSocket webSocket, ByteBuffer message) {
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            open = false;
            inbox.offer(CLOSED);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            open = false;
            inbox.offer(CLOSED);
        }
    }
}
