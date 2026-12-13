package com.findparty.api.service.feed;

import com.findparty.api.model.feed.Activity;
import com.findparty.api.repository.feed.ActivityRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.event.DomainEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static com.findparty.api.support.TestFixtures.fixedClock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ActivityRecorderTest {

    @Mock ActivityRepository activities;
    @Mock UserRepository users;
    @Mock PartyRepository parties;

    private ActivityRecorder recorder;

    @BeforeEach
    void setUp() {
        recorder = new ActivityRecorder(activities, users, parties, fixedClock());
    }

    @Test
    void partyPublishedByAUserGoesToTheFeed() {
        recorder.on(new DomainEvent.PartyPublished(7L, 1L));

        verify(activities).save(any(Activity.class));
    }

    /** Festa nova trazida pela importação avisa quem segue o local, mas não tem um usuário autor para o feed. */
    @Test
    void systemEventsStayOutOfTheFeed() {
        recorder.on(new DomainEvent.PartyPublished(DomainEvent.SYSTEM, 1L));

        verifyNoInteractions(activities, users, parties);
    }
}
