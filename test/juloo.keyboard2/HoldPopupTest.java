package juloo.keyboard2;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static juloo.keyboard2.TestUtils.key;
import static org.junit.Assert.*;

public class HoldPopupTest
{
  static HoldPopup popup(int count, float anchorX, float anchorY)
  {
    List<KeyValue> options = new ArrayList<KeyValue>();
    for (int i = 0; i < count; i++)
      options.add(key(String.valueOf((char)('a' + i))));
    float rowTop = (float)Math.floor(anchorY / 40) * 40;
    return HoldPopup.open(options, anchorX, anchorY, 360, 160, 40, rowTop, rowTop + 40);
  }

  @Test public void releasesOnTheActualCellOrCancelOutside()
  {
    HoldPopup p = popup(3, 180, 100);
    assertNull(p.valueAt(180, 100));
    p.move(180, 60);
    assertEquals(key("b"), p.valueAt(180, 60));
    assertEquals(key("c"), p.valueAt(220, 60));
    assertNull(p.valueAt(240, 60));
    assertNull(p.valueAt(180, 100));
  }

  @Test public void pageControlCyclesOnEntryAndDoesNotCommit()
  {
    HoldPopup p = popup(18, 180, 100);
    assertEquals(key("a"), p.valueAt(20, 60));
    assertNull(p.valueAt(340, 60));
    p.move(340, 60);
    p.move(345, 60);
    assertEquals(key("i"), p.valueAt(20, 60));
    p.move(20, 60);
    p.move(340, 60);
    assertEquals(key("q"), p.valueAt(20, 60));
    assertNull(p.valueAt(100, 60));
    p.move(20, 60);
    p.move(340, 60);
    assertEquals(key("a"), p.valueAt(20, 60));
  }

  @Test public void topAndSideEdgesStayInsideTheKeyboard()
  {
    HoldPopup p = popup(3, 359, 5);
    assertEquals(key("c"), p.valueAt(359, 60));
    assertNull(p.valueAt(360, 60));
    assertNull(p.valueAt(359, 5));
    p = popup(3, 1, 155);
    assertEquals(key("a"), p.valueAt(1, 100));
    assertNull(p.valueAt(-1, 100));
    assertNull(p.valueAt(1, 155));
  }
}
