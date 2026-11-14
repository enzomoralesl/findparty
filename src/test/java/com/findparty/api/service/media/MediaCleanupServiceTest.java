package com.findparty.api.service.media;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import com.findparty.api.repository.media.MediaReferenceRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.props;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MediaCleanupServiceTest {

    /** Storage falso em memória: registra o cutoff pedido e as remoções. */
    static class FakeStorage implements StorageService {
        final List<String> keys = new ArrayList<>(List.of("public/party/u1/a.jpg", "public/post/u1/b.png",
                "public/avatar/u2/c.webp"));
        final List<String> deleted = new ArrayList<>();
        Instant requestedCutoff = Instant.EPOCH;

        @Override public PresignedUpload presignUpload(String key, String contentType, long sizeBytes) { throw new UnsupportedOperationException(); }
        @Override public String publicUrl(String key) { return key; }
        @Override public boolean exists(String key) { return keys.contains(key); }

        @Override
        public void forEachObjectOlderThan(Instant cutoff, Consumer<String> consumer) {
            requestedCutoff = cutoff;
            keys.forEach(consumer);
        }

        @Override
        public void delete(String key) {
            deleted.add(key);
        }
    }

    @Test
    void deletesOnlyUnreferencedKeysOlderThanRetention() {
        FakeStorage storage = new FakeStorage();
        MediaReferenceRepository references = mock(MediaReferenceRepository.class);
        when(references.findReferenced(anyCollection())).thenReturn(Set.of("public/party/u1/a.jpg"));
        var service = new MediaCleanupService(storage, references, props(), new SimpleMeterRegistry(), fixedClock());

        int removed = service.purgeOrphans();

        assertThat(removed).isEqualTo(2);
        assertThat(storage.deleted).containsExactlyInAnyOrder("public/post/u1/b.png", "public/avatar/u2/c.webp");
        assertThat(storage.requestedCutoff).isEqualTo(NOW.minusSeconds(24 * 3600)); // retenção de 24h
    }
}
