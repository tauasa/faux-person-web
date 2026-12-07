package org.tauasa.faux.web;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.ModelAndView;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Answers a {@link BadParameterException} with 400 naming the parameter: as
 * the page with the message, for a browser asking for HTML, and as one line
 * of plain text for anything else, such as cURL asking for CSV. A busy server
 * is 503, on the error page or as plain text the same way. Every other error
 * goes to Spring Boot's error controller, which renders {@code error.html} for
 * a browser and JSON for anything else.
 */
@ControllerAdvice
public class BadRequestAdvice {

    private final FauxWebProperties properties;

    public BadRequestAdvice(FauxWebProperties properties) {
        this.properties = properties;
    }

    @ExceptionHandler(BadParameterException.class)
    public Object badParameter(BadParameterException e, HttpServletRequest request) {
        boolean html = wantsHtml(request);
        Kind kind = kindOf(request);
        if (html && kind != null) {
            ModelAndView page = new ModelAndView("rows",
                    Map.of("view", PageView.error(kind, properties, e.getMessage())));
            page.setStatus(HttpStatus.BAD_REQUEST);
            return page;
        }
        return ResponseEntity.badRequest().contentType(MediaType.TEXT_PLAIN)
                .body("400 Bad Request: " + e.getMessage() + "\n");
    }

    /**
     * Every work permit was taken: try again shortly. The error page for a page asked for as HTML,
     * plain text for anything else, such as a download, with {@code Retry-After} either way.
     */
    @ExceptionHandler(RowStore.BusyException.class)
    public Object busy(HttpServletRequest request, HttpServletResponse response) {
        if (wantsHtml(request) && kindOf(request) != null) {
            response.setHeader("Retry-After", "2");
            ModelAndView page = new ModelAndView("error",
                    Map.of("status", 503, "error", HttpStatus.SERVICE_UNAVAILABLE.getReasonPhrase()));
            page.setStatus(HttpStatus.SERVICE_UNAVAILABLE);
            return page;
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header("Retry-After", "2")
                .contentType(MediaType.TEXT_PLAIN).body("503 Service Unavailable: busy, try again shortly\n");
    }

    /** No {@code format}, or {@code html}: the page, not a file. */
    private static boolean wantsHtml(HttpServletRequest request) {
        String format = request.getParameter("format");
        return format == null || format.isBlank() || format.strip().equalsIgnoreCase("html");
    }

    private static Kind kindOf(HttpServletRequest request) {
        Object vars = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (vars instanceof Map<?, ?> map && map.get("kind") instanceof String path) {
            return Kind.forPath(path).orElse(null);
        }
        return null;
    }
}
