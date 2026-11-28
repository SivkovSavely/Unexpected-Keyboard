package juloo.keyboard2;

import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class SpacebarLabelTest
{
  private final KeyValue space = KeyValue.getKeyByName("space");

  private KeyboardData layout(String name)
  {
    return new KeyboardData(Collections.emptyList(), 1f, null, null, null,
        name, false, false, false);
  }

  @Test
  public void space_uses_the_displayed_layout_name()
  {
    assertEquals("QWERTY (US)", layout("QWERTY (US)").spacebar_label(space, true));
    assertEquals("\u0627\u0644\u0639\u0631\u0628\u064a\u0629 \ud83c\udf0d",
        layout("\u0627\u0644\u0639\u0631\u0628\u064a\u0629 \ud83c\udf0d").spacebar_label(space, true));
  }

  @Test
  public void special_layout_keeps_the_space_icon()
  {
    assertNull(layout("Greek Math").spacebar_label(space, false));
  }

  @Test
  public void unnamed_layout_keeps_the_space_icon()
  {
    assertNull(layout(null).spacebar_label(space, true));
    assertNull(layout("").spacebar_label(space, true));
    assertNull(layout(" \t\u2003\u00a0").spacebar_label(space, true));
  }

  @Test
  public void modifiers_that_replace_space_keep_their_own_label()
  {
    KeyboardData kw = layout("QWERTY (US)");
    assertNull(kw.spacebar_label(KeyModifier.modify(space, KeyValue.Modifier.FN), true));
    assertNull(kw.spacebar_label(KeyModifier.modify(space, KeyValue.Modifier.CTRL), true));
  }
}
