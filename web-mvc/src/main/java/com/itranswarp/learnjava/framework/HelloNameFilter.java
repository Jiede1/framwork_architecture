package com.itranswarp.learnjava.framework;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

/**
 * A learning filter for request modification.
 *
 * This filter demonstrates the exact idea described in the tutorial:
 * instead of changing controller code, we wrap the original request and
 * replace selected request parameters before the request continues.
 *
 * Try:
 *   /hello?name=bob
 *
 * After this filter runs, the controller will observe:
 *   name = Filtered-bob
 */
@WebFilter("/*")
public class HelloNameFilter implements Filter {

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        // This demo filter only cares about HTTP requests.
        if (!(request instanceof HttpServletRequest)) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletRequest req = (HttpServletRequest) request;
        String path = req.getRequestURI().substring(req.getContextPath().length());

        // Only rewrite the /hello request so the learning effect is obvious.
        if (!"/hello".equals(path)) {
            chain.doFilter(request, response);
            return;
        }

        // Read the original request parameter first.
        String originalName = req.getParameter("name");

        // If there is no name parameter, keep the original request unchanged.
        if (originalName == null || originalName.isBlank()) {
            chain.doFilter(request, response);
            return;
        }

        // Build the modified value that downstream code will observe.
        String modifiedName = "Filtered-" + originalName.trim();

        // Pass a wrapped request downstream.
        chain.doFilter(new ModifiedNameRequest(req, modifiedName), response);
    }

    /**
     * Request wrapper used to override request parameters.
     *
     * The controller still receives an HttpServletRequest, but selected
     * parameter methods now behave as if the browser had sent a different
     * value for "name".
     */
    static class ModifiedNameRequest extends HttpServletRequestWrapper {

        private final String modifiedName;

        ModifiedNameRequest(HttpServletRequest request, String modifiedName) {
            super(request);
            this.modifiedName = modifiedName;
        }

        @Override
        public String getParameter(String name) {
            if ("name".equals(name)) {
                return this.modifiedName;
            }
            return super.getParameter(name);
        }

        @Override
        public String[] getParameterValues(String name) {
            if ("name".equals(name)) {
                return new String[] { this.modifiedName };
            }
            return super.getParameterValues(name);
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            Map<String, String[]> map = new HashMap<>(super.getParameterMap());
            map.put("name", new String[] { this.modifiedName });
            return map;
        }
    }
}
