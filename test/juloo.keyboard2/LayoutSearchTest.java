package juloo.keyboard2.prefs;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class LayoutSearchTest
{
  private final String[] labels = { "System settings", "QWERTY (US)", "Čeština (QWERTZ)", "Custom layout" };
  private final List<String> ids = Arrays.asList("system", "latn_qwerty_us", "latn_qwertz_cz", "custom");

  @Test
  public void matches_name_or_id_without_changing_catalog_index()
  {
    assertEquals(Arrays.asList(2), LayoutSearch.matching_indices(labels, ids, " CESTINA "));
    assertEquals(Arrays.asList(1), LayoutSearch.matching_indices(labels, ids, "latn_qwerty_us"));
    assertEquals(Arrays.asList(2, 3), LayoutSearch.matching_indices(labels, ids, "c"));
  }

  @Test
  public void clearing_query_restores_full_order()
  {
    assertEquals(Collections.emptyList(), LayoutSearch.matching_indices(labels, ids, "dvorak"));
    assertEquals(Arrays.asList(0, 1, 2, 3), LayoutSearch.matching_indices(labels, ids, "  "));
  }
}
