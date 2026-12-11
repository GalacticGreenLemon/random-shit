package dev.kinetic.pack;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import net.kyori.adventure.key.Key;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Answers plain HTTP requests that arrive on the Minecraft port, so the
 * resource pack can be downloaded from the same address and port players join
 * with. Hosts that only give you one port work without any extra setup.
 *
 * <p>A Minecraft connection never starts with the bytes {@code "GET "} (its
 * first byte is a packet length, and 'G' would announce a 71-byte packet whose
 * id is not the handshake id), so a connection is either recognised as HTTP or
 * handed back to the game untouched after its first few bytes.
 *
 * <p>Paper's {@code ChannelInitializeListenerHolder} is internal, so it is
 * reached through reflection; if it ever goes away {@link #install} returns
 * false and the caller falls back to a separate port.
 */
final class GamePortHttp {
    private static final String HOLDER = "io.papermc.paper.network.ChannelInitializeListenerHolder";
    private static final String LISTENER = "io.papermc.paper.network.ChannelInitializeListener";
    private static final Key KEY = Key.key("kinetic", "resource_pack_http");
    private static final String HANDLER_NAME = "kinetic_pack_http";
    private static final byte[] GET = "GET ".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] HEAD = "HEAD ".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_REQUEST = 8192;

    /** Supplies the zip bytes (or null when not built) and the path to serve them at. */
    interface Content {
        byte[] zip();

        String path();
    }

    private GamePortHttp() {
    }

    static boolean install(Content content, BiConsumer<SocketAddress, String> onRequest) throws ReflectiveOperationException {
        Class<?> holder = Class.forName(HOLDER);
        Class<?> listenerType = Class.forName(LISTENER);
        Supplier<Sniffer> factory = () -> new Sniffer(content, onRequest);
        Object listener = Proxy.newProxyInstance(GamePortHttp.class.getClassLoader(), new Class<?>[]{listenerType},
                (proxy, method, args) -> switch (method.getName()) {
                    case "afterInitChannel" -> {
                        Channel ch = (Channel) args[0];
                        if (ch.pipeline().get(HANDLER_NAME) == null) ch.pipeline().addFirst(HANDLER_NAME, factory.get());
                        yield null;
                    }
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "KineticServer resource pack listener";
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        Method add = holder.getMethod("addListener", Key.class, listenerType);
        add.invoke(null, KEY, listener);
        return true;
    }

    static void uninstall() {
        try {
            Class.forName(HOLDER).getMethod("removeListener", Key.class).invoke(null, KEY);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Never installed, or the server is going away anyway.
        }
    }

    /** Sits first in a new connection's pipeline until it knows what the connection is. */
    private static final class Sniffer extends ChannelInboundHandlerAdapter {
        private final Content content;
        private final BiConsumer<SocketAddress, String> onRequest;
        private ByteBuf buffer;
        private boolean http;
        private boolean answered;

        Sniffer(Content content, BiConsumer<SocketAddress, String> onRequest) {
            this.content = content;
            this.onRequest = onRequest;
        }

        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) {
            if (!(msg instanceof ByteBuf in) || answered) {
                if (answered) io.netty.util.ReferenceCountUtil.release(msg);
                else ctx.fireChannelRead(msg);
                return;
            }
            if (buffer == null) buffer = ctx.alloc().buffer(Math.max(64, in.readableBytes()));
            buffer.writeBytes(in);
            in.release();

            if (!http) {
                int verdict = Math.max(prefixMatch(buffer, GET), prefixMatch(buffer, HEAD));
                if (verdict < 0) {
                    passThrough(ctx);
                    return;
                }
                if (verdict == 0) return; // not enough bytes yet to tell
                http = true;
            }
            int end = headerEnd(buffer);
            if (end < 0) {
                if (buffer.readableBytes() > MAX_REQUEST) respond(ctx, 431, "Request Header Fields Too Large", null, false);
                return;
            }
            String head = buffer.toString(buffer.readerIndex(), end, StandardCharsets.ISO_8859_1);
            String[] requestLine = head.substring(0, Math.max(0, head.indexOf('\r'))).split(" ");
            boolean headOnly = requestLine.length > 0 && requestLine[0].equals("HEAD");
            String path = requestLine.length > 1 ? requestLine[1] : "/";
            int query = path.indexOf('?');
            if (query >= 0) path = path.substring(0, query);
            onRequest.accept(ctx.channel().remoteAddress(), path);

            byte[] zip = content.zip();
            if (zip == null || !path.equals(content.path())) {
                respond(ctx, 404, "Not Found", null, headOnly);
            } else {
                respond(ctx, 200, "OK", zip, headOnly);
            }
        }

        /** 1 = starts with the method, 0 = could still, -1 = cannot. */
        private static int prefixMatch(ByteBuf buf, byte[] method) {
            int n = Math.min(buf.readableBytes(), method.length);
            for (int i = 0; i < n; i++) {
                if (buf.getByte(buf.readerIndex() + i) != method[i]) return -1;
            }
            return n == method.length ? 1 : 0;
        }

        private static int headerEnd(ByteBuf buf) {
            int start = buf.readerIndex();
            int limit = buf.writerIndex() - 3;
            for (int i = start; i < limit; i++) {
                if (buf.getByte(i) == '\r' && buf.getByte(i + 1) == '\n'
                        && buf.getByte(i + 2) == '\r' && buf.getByte(i + 3) == '\n') {
                    return i - start;
                }
            }
            return -1;
        }

        private void passThrough(ChannelHandlerContext ctx) {
            ByteBuf data = buffer;
            buffer = null;
            ctx.pipeline().remove(this);
            ctx.fireChannelRead(data);
        }

        private void respond(ChannelHandlerContext ctx, int code, String reason, byte[] body, boolean headOnly) {
            answered = true;
            releaseBuffer();
            int length = body == null ? 0 : body.length;
            String header = "HTTP/1.1 " + code + " " + reason + "\r\n"
                    + "Content-Type: " + (body == null ? "text/plain" : "application/zip") + "\r\n"
                    + "Content-Length: " + length + "\r\n"
                    + "Cache-Control: no-cache\r\n"
                    + "Connection: close\r\n\r\n";
            ctx.write(Unpooled.copiedBuffer(header, StandardCharsets.US_ASCII));
            if (body != null && !headOnly) ctx.write(Unpooled.wrappedBuffer(body));
            ctx.writeAndFlush(Unpooled.EMPTY_BUFFER).addListener(ChannelFutureListener.CLOSE);
        }

        private void releaseBuffer() {
            if (buffer != null) {
                buffer.release();
                buffer = null;
            }
        }

        @Override
        public void handlerRemoved(ChannelHandlerContext ctx) {
            releaseBuffer();
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) throws Exception {
            releaseBuffer();
            super.channelInactive(ctx);
        }
    }
}
