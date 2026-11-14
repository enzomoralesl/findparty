package com.findparty.api.security;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;

import com.findparty.api.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

/** Escreve Problem Details em filtros (fora do DispatcherServlet), sem depender do Jackson. */
public final class ProblemResponseWriter {

    private ProblemResponseWriter() {
    }

    public static void write(HttpServletResponse response, HttpStatus status, String code, String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        String json = "{\"type\":\"" + ApiException.PROBLEM_BASE + code + "\""
                + ",\"title\":\"" + escape(status.getReasonPhrase()) + "\""
                + ",\"status\":" + status.value()
                + ",\"detail\":\"" + escape(detail) + "\""
                + ",\"code\":\"" + escape(code) + "\"}";
        response.getWriter().write(json);
    }

    private static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
