package juloo.keyboard2;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import static juloo.keyboard2.TestUtils.key;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
public class SwipeHoldPreviewTest implements LayoutEditorPreview.Listener
{
  private KeyValue result;

  @Test public void tryModeCanHoldASwipeOnlyKeyAndUsesTheAuthoredLocaleSlot() throws Exception
  {
    Context context = RuntimeEnvironment.getApplication();
    SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
    LayoutEditorPreview preview = new LayoutEditorPreview(context, this);
    KeyboardData data = KeyboardData.parse_keyboard(HoldOptionsTest.parser(
        "<keyboard bottom_row='false'><row><key n='loc !'/></row></keyboard>"), false);
    preview.show(data, true, -1, -1);
    preview.layout(0, 0, 320, 160);
    KeyboardData.Key swipeOnly = data.rows.get(0).keys.get(0);
    assertNull(preview.openHoldPopup(swipeOnly, null, Pointers.Modifiers.EMPTY, 160, 80));
    prefs.edit().putBoolean("hold_popup_include_swipes", true).commit();

    HoldPopup popup = preview.openHoldPopup(swipeOnly, null, Pointers.Modifiers.EMPTY, 160, 80);
    assertNotNull(popup);
    assertEquals(key("!"), popup.value(0));
    long down = SystemClock.uptimeMillis();
    touch(preview, down, MotionEvent.ACTION_DOWN, 160, 80);
    shadowOf(Looper.getMainLooper()).idleFor(ViewConfiguration.getLongPressTimeout(), TimeUnit.MILLISECONDS);
    touch(preview, down, MotionEvent.ACTION_UP, popup.left + popup.cellWidth / 2, popup.top + popup.height / 2);
    assertEquals(key("!"), result);
  }

  @Test public void popupStaysAboveTheHeldRowEvenWhenPressingItsBottomEdge() throws Exception
  {
    Context context = RuntimeEnvironment.getApplication();
    LayoutEditorPreview preview = new LayoutEditorPreview(context, this);
    KeyboardData data = KeyboardData.parse_keyboard(HoldOptionsTest.parser(
        "<keyboard bottom_row='false'><row><key c='a'/></row>"
        + "<row><key c='e'><hold value='é'/></key></row></keyboard>"), false);
    preview.show(data, true, -1, -1);
    preview.layout(0, 0, 320, 160);
    KeyboardData.Key held = data.rows.get(1).keys.get(0);

    HoldPopup popup = preview.openHoldPopup(held, key("e"), Pointers.Modifiers.EMPTY, 160, 140);
    assertNotNull(popup);
    assertTrue(popup.top + popup.height <= 80);
    assertNull(popup.valueAt(160, 140));
  }

  private static void touch(LayoutEditorPreview preview, long down, int action, float x, float y)
  {
    MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
    preview.onTouchEvent(event);
    event.recycle();
  }

  @Override public void selectKey(int row, int column) {}
  @Override public void showResult(KeyValue key) { result = key; }
}
