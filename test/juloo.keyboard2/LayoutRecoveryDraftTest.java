package juloo.keyboard2;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LayoutRecoveryDraftTest
{
  @Rule public TemporaryFolder cache = new TemporaryFolder();

  @Test public void oversizedDraftRoundTripsThroughSmallToken() throws Exception
  {
    StringBuilder source = new StringBuilder("<keyboard>\n");
    while (source.length() < 1024 * 1024)
      source.append("<!-- edited \u00e9 \ud83d\ude00 -->\n");
    source.append("</keyboard>");

    String token = LayoutRecoveryDraft.save(cache.getRoot(), source.toString());

    assertTrue(token.length() < 100);
    assertEquals(source.toString(), LayoutRecoveryDraft.load(cache.getRoot(), token));
  }

  @Test public void discardedSnapshotCannotBeRestored() throws Exception
  {
    String token = LayoutRecoveryDraft.save(cache.getRoot(), "unsaved edit");

    LayoutRecoveryDraft.discard(cache.getRoot(), token);

    assertEquals(0, cache.getRoot().list().length);
    assertThrows(java.io.IOException.class, () -> LayoutRecoveryDraft.load(cache.getRoot(), token));
  }
}
