package com.supportdesk.ticket;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TicketStatusTest {

    @Test
    void openCanMoveToAllOtherStatuses() {
        assertThat(TicketStatus.OPEN.canTransitionTo(TicketStatus.IN_PROGRESS)).isTrue();
        assertThat(TicketStatus.OPEN.canTransitionTo(TicketStatus.RESOLVED)).isTrue();
        assertThat(TicketStatus.OPEN.canTransitionTo(TicketStatus.CLOSED)).isTrue();
    }

    @Test
    void closedIsFinal() {
        for (TicketStatus next : TicketStatus.values()) {
            assertThat(TicketStatus.CLOSED.canTransitionTo(next)).isFalse();
        }
    }

    @Test
    void resolvedCanReopenOrClose() {
        assertThat(TicketStatus.RESOLVED.canTransitionTo(TicketStatus.OPEN)).isTrue();
        assertThat(TicketStatus.RESOLVED.canTransitionTo(TicketStatus.IN_PROGRESS)).isTrue();
        assertThat(TicketStatus.RESOLVED.canTransitionTo(TicketStatus.CLOSED)).isTrue();
    }
}
