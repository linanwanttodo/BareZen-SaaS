package com.barezen.saas.common.security.trace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.web.MdcKeys;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TraceContextFilterTest {

    private static final Pattern TRACE_PARENT = Pattern.compile("^00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}$");
    private static final String UPSTREAM = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";

    @Test
    void generatesNewTraceByDefault() throws ServletException, IOException {
        TraceContextFilter filter = new TraceContextFilter(false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("traceparent", UPSTREAM);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String traceParent = response.getHeader("traceparent");
        assertNotNull(traceParent);
        assertTrue(TRACE_PARENT.matcher(traceParent).matches());
        // 不信任外部 traceparent：生成的 trace id 必须与传入的不同
        assertNotEquals("4bf92f3577b34da6a3ce929d0e0e4736", MDC.get(MdcKeys.TRACE_ID));
        assertNotNull(response.getHeader("X-Request-Id"));
    }

    @Test
    void continuesUpstreamTraceWhenTrusted() throws ServletException, IOException {
        TraceContextFilter filter = new TraceContextFilter(true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("traceparent", UPSTREAM);
        MockHttpServletResponse response = new MockHttpServletResponse();
        String[] captured = new String[1];
        jakarta.servlet.FilterChain chain = (req, res) -> captured[0] = MDC.get(MdcKeys.TRACE_ID);

        filter.doFilter(request, response, chain);

        assertEquals("4bf92f3577b34da6a3ce929d0e0e4736", captured[0]);
    }

    @Test
    void ignoresMalformedTraceParent() throws ServletException, IOException {
        TraceContextFilter filter = new TraceContextFilter(true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("traceparent", "not-a-valid-traceparent");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertTrue(TRACE_PARENT.matcher(response.getHeader("traceparent")).matches());
    }

    @Test
    void clearsMdcAfterRequest() throws ServletException, IOException {
        TraceContextFilter filter = new TraceContextFilter(false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(null, MDC.get(MdcKeys.TRACE_ID));
        assertEquals(null, MDC.get(MdcKeys.SPAN_ID));
        assertEquals(null, MDC.get(MdcKeys.REQUEST_ID));
    }
}
