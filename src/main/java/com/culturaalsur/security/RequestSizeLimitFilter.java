package com.culturaalsur.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Rejects oversized request bodies before they are read into memory.
 *
 * Image uploads (POST /api/media) get their own, larger limit; every other
 * request is JSON and stays small. Without a limit a single request could
 * exhaust the heap. Bodies without a Content-Length
 * (chunked uploads) are refused, since their size cannot be checked up front;
 * browsers always send a Content-Length for the JSON requests this API takes.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestSizeLimitFilter extends OncePerRequestFilter {

    /** Multipart overhead (boundaries, part headers) on top of the file itself. */
    private static final long MULTIPART_OVERHEAD = 64 * 1024;

    private final long maxBytes;
    private final long maxUploadBytes;

    public RequestSizeLimitFilter(@Value("${security.max-request-bytes:2097152}") long maxBytes,
                                  @Value("${media.max-upload-bytes:15728640}") long maxUploadBytes) {
        this.maxBytes = maxBytes;
        this.maxUploadBytes = maxUploadBytes + MULTIPART_OVERHEAD;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        long length = request.getContentLengthLong();
        boolean hasBody = length > 0 || request.getHeader("Transfer-Encoding") != null;

        if (hasBody && length < 0) {
            // setStatus, not sendError: sendError forwards to /error, which the
            // security chain would answer with 401 instead.
            response.setStatus(HttpServletResponse.SC_LENGTH_REQUIRED);
            return;
        }
        boolean upload = "POST".equals(request.getMethod()) && "/api/media".equals(request.getRequestURI());
        if (length > (upload ? maxUploadBytes : maxBytes)) {
            response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            return;
        }
        chain.doFilter(request, response);
    }
}
