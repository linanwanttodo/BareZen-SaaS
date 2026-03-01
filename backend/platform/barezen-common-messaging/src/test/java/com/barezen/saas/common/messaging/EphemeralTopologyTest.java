package com.barezen.saas.common.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EphemeralTopologyTest {

    @Test
    void createsDisposableQueueWithDeadLetterChain() {
        EphemeralTopology topology = new EphemeralTopology("topology-probe");

        assertEquals("barezen.test.topology-probe", topology.businessQueue().getName());
        assertEquals("barezen.test.topology-probe.dlq", topology.deadLetterQueue().getName());
        assertTrue(topology.businessQueue().isDurable());
        assertEquals("barezen.events.dlx",
                topology.businessQueue().getArguments().get("x-dead-letter-exchange"));
        assertEquals(2, topology.bindings().size());
    }
}
