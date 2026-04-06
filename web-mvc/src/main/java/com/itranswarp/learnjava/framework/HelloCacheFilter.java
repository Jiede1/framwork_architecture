package com.itranswarp.learnjava.framework;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

/**
 * A learning filter for response interception and simple response caching.
 *
 * What it demonstrates:
 * 1. The downstream servlet/template does NOT write directly to the real socket.
 * 2. Instead, it writes into our wrapped response first.
 * 3. We capture that generated HTML in memory.
 * 4. Then we can cache it, modify it, and finally write it to the real response.
 *
 * Try:
 *   /hello?name=bob
 *
 * The first request will be rendered normally and cached.
 * The second request with the same URL will be served from memory cache.
 */
@WebFilter("/*")
public class HelloCacheFilter implements Filter {

    // Very small demo cache: full request URI -> rendered HTML bytes.
    private final Map<String, byte[]> cache = new ConcurrentHashMap<>();

    @Override
    public void doFilter(jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest) || !(response instanceof HttpServletResponse)) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        String path = req.getRequestURI().substring(req.getContextPath().length());

        // Only cache GET /hello requests so the example stays easy to observe.
        if (!"GET".equalsIgnoreCase(req.getMethod()) || !"/hello".equals(path)) {
            chain.doFilter(request, response);
            return;
        }

        String query = req.getQueryString();
        String cacheKey = query == null ? path : path + "?" + query;

        byte[] cached = cache.get(cacheKey);
        if (cached != null) {
            resp.setContentType("text/html");
            resp.setCharacterEncoding("UTF-8");
            resp.setHeader("X-Demo-Cache", "HIT");
            resp.getOutputStream().write(cached);
            resp.getOutputStream().flush();
            return;
        }

        // Wrap the response so downstream code writes into memory first.
        BufferedResponseWrapper wrapper = new BufferedResponseWrapper(resp);
        chain.doFilter(request, wrapper);

        // Read what downstream code produced.
        byte[] body = wrapper.toByteArray();

        // Store the generated result in cache.
        cache.put(cacheKey, body);

        // Now write the captured content into the real response.
        resp.setContentType(wrapper.getCapturedContentType("text/html"));
        resp.setCharacterEncoding(wrapper.getCapturedCharacterEncoding("UTF-8"));
        resp.setHeader("X-Demo-Cache", "MISS");
        resp.getOutputStream().write(body);
        resp.getOutputStream().flush();
    }

    /**
     * Fake response object used to capture downstream output in memory.
     *
     * Downstream code thinks it is writing to the normal HttpServletResponse,
     * but in reality it writes into byteStream.
     */
    static class BufferedResponseWrapper extends HttpServletResponseWrapper {

        private final ByteArrayOutputStream byteStream = new ByteArrayOutputStream();
        private final ServletOutputStream outputStream = new MemoryServletOutputStream(byteStream);
        private PrintWriter writer;
        private String contentType;
        private String characterEncoding;

        BufferedResponseWrapper(HttpServletResponse response) {
            super(response);
        }

        @Override
        public void setContentType(String type) {
            this.contentType = type;
        }

        @Override
        public String getContentType() {
            return this.contentType;
        }

        @Override
        public void setCharacterEncoding(String charset) {
            this.characterEncoding = charset;
        }

        @Override
        public String getCharacterEncoding() {
            return this.characterEncoding;
        }

        @Override
        public ServletOutputStream getOutputStream() {
            return this.outputStream;
        }

        @Override
        public PrintWriter getWriter() {
            if (this.writer == null) {
                String charset = this.characterEncoding == null ? "UTF-8" : this.characterEncoding;
                this.writer = new PrintWriter(new OutputStreamWriter(this.byteStream, StandardCharsets.UTF_8));
            }
            return this.writer;
        }

        byte[] toByteArray() throws IOException {
            if (this.writer != null) {
                this.writer.flush();
            }
            this.outputStream.flush();
            return this.byteStream.toByteArray();
        }

        String getCapturedContentType(String defaultValue) {
            return this.contentType == null ? defaultValue : this.contentType;
        }

        String getCapturedCharacterEncoding(String defaultValue) {
            return this.characterEncoding == null ? defaultValue : this.characterEncoding;
        }
    }

    /**
     * Minimal ServletOutputStream backed by a ByteArrayOutputStream.
     */
    static class MemoryServletOutputStream extends ServletOutputStream {

        private final ByteArrayOutputStream out;

        MemoryServletOutputStream(ByteArrayOutputStream out) {
            this.out = out;
        }

        @Override
        public void write(int b) {
            out.write(b);
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setWriteListener(WriteListener writeListener) {
            // Async I/O is not needed for this demo.
        }
    }
}
