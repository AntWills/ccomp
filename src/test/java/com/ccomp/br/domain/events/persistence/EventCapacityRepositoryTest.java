package com.ccomp.br.domain.events.persistence;

import com.ccomp.br.domain.events.core.enums.EnumEventCategory;
import com.ccomp.br.domain.events.core.enums.EnumEventFormat;
import com.ccomp.br.domain.events.core.persistence.Event;
import com.ccomp.br.domain.events.core.persistence.EventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class EventCapacityRepositoryTest {

    @Autowired
    private EventRepository eventRepository;

    @Test
    void updateMaxCapacityPersistsNewLimit() {
        Event event = createEvent();

        int updatedRows = eventRepository.updateMaxCapacity(event.getId(), 75);

        assertThat(updatedRows).isEqualTo(1);
        assertThat(eventRepository.findById(event.getId()))
                .get()
                .extracting(Event::getMaxCapacity)
                .isEqualTo(75);
    }

    @Test
    void updateMaxCapacityWithNullRemovesLimit() {
        Event event = createEvent();

        int updatedRows = eventRepository.updateMaxCapacity(event.getId(), null);

        assertThat(updatedRows).isEqualTo(1);
        assertThat(eventRepository.findById(event.getId()))
                .get()
                .extracting(Event::getMaxCapacity)
                .isNull();
    }

    private Event createEvent() {
        return eventRepository.saveAndFlush(Event.builder()
                .title("Evento " + UUID.randomUUID())
                .slug("evento-capacidade-" + UUID.randomUUID())
                .category(EnumEventCategory.ACADEMIC_EDUCATIONAL)
                .format(EnumEventFormat.IN_PERSON)
                .ownerId(UUID.randomUUID())
                .maxCapacity(120)
                .build());
    }
}
