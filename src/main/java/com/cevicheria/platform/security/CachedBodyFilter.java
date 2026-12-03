package com.cevicheria.platform.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Guarda el cuerpo JSON de las solicitudes de escritura para que {@link TenantGuardInterceptor}
 * pueda leer el negocio indicado sin consumir el cuerpo que luego necesita el controlador.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CachedBodyFilter extends OncePerRequestFilter
{
    static final String BODY_ATTRIBUTE = CachedBodyFilter.class.getName() + ".body";
    private static final int MAX_BODY = 1_048_576;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException
    {
        String method = request.getMethod();
        String type = request.getContentType();
        boolean write = "POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method) || "DELETE".equals(method);
        if (!write || type == null || !type.toLowerCase().contains("json"))
        {
            chain.doFilter(request, response);
            return;
        }
        byte[] body = request.getInputStream().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY)
        {
            response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            return;
        }
        CachedBodyRequest wrapped = new CachedBodyRequest(request, body);
        wrapped.setAttribute(BODY_ATTRIBUTE, new String(body, StandardCharsets.UTF_8));
        chain.doFilter(wrapped, response);
    }

    private static final class CachedBodyRequest extends HttpServletRequestWrapper
    {
        private final byte[] body;

        CachedBodyRequest(HttpServletRequest request, byte[] body)
        {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream()
        {
            ByteArrayInputStream source = new ByteArrayInputStream(body);
            return new ServletInputStream()
            {
                @Override
                public boolean isFinished()
                {
                    return source.available() == 0;
                }

                @Override
                public boolean isReady()
                {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener)
                {
                    throw new UnsupportedOperationException();
                }

                @Override
                public int read()
                {
                    return source.read();
                }

                @Override
                public int read(byte[] b, int off, int len)
                {
                    return source.read(b, off, len);
                }
            };
        }

        @Override
        public BufferedReader getReader()
        {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }

        @Override
        public int getContentLength()
        {
            return body.length;
        }

        @Override
        public long getContentLengthLong()
        {
            return body.length;
        }
    }
}
