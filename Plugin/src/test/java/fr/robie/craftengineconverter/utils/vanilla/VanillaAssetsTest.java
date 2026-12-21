package fr.robie.craftengineconverter.utils.vanilla;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanillaAssetsTest {

    /** Blocks on read until closed, then reports the end of the stream, as the HTTP client's body stream does. */
    private static final class StalledStream extends InputStream {
        private final CountDownLatch closed = new CountDownLatch(1);

        @Override
        public int read() throws IOException {
            try {
                this.closed.await();
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
            return -1;
        }

        @Override
        public void close() {
            this.closed.countDown();
        }
    }

    @Test
    void aStalledDownloadFailsInsteadOfHanging() {
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(1);
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(10), () -> {
            try (InputStream in = new VanillaAssets.DeadlineInputStream(new StalledStream(), deadline, TimeUnit.MILLISECONDS.toNanos(200))) {
                IOException e = assertThrows(IOException.class, in::read);
                assertEquals("The download was given up: it stalled", e.getMessage());
            }
        });
    }

    @Test
    void aDownloadPastItsDeadlineFails() {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(200);
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(10), () -> {
            try (InputStream in = new VanillaAssets.DeadlineInputStream(new StalledStream(), deadline, TimeUnit.MINUTES.toNanos(1))) {
                IOException e = assertThrows(IOException.class, in::read);
                assertEquals("The download was given up: it took too long", e.getMessage());
            }
        });
    }

    @Test
    void aHealthyDownloadReadsThrough() throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(1);
        try (InputStream in = new VanillaAssets.DeadlineInputStream(new ByteArrayInputStream(new byte[]{1, 2, 3}), deadline, TimeUnit.MINUTES.toNanos(1))) {
            assertEquals(3, in.readAllBytes().length);
        }
    }

    @Test
    void onlyPlainVersionIdsNameACacheFolder() {
        assertTrue(VanillaAssets.isValidVersion("1.21.11"));
        assertTrue(VanillaAssets.isValidVersion("26.1"));
        assertTrue(VanillaAssets.isValidVersion("25w14a"));
        assertTrue(VanillaAssets.isValidVersion("1.21.5-rc1"));
        for (String bad : new String[]{"", ".", "..", "../..", "../plugins", "1.21/../../x", "C:\\x", "/etc", "a..b", " 1.21"}) {
            assertFalse(VanillaAssets.isValidVersion(bad), bad);
            assertThrows(IllegalArgumentException.class, () -> new VanillaAssets(Path.of("cache"), bad), bad);
        }
    }
}
