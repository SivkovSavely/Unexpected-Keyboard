package juloo.keyboard2;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import android.os.SystemClock;
import java.util.concurrent.TimeUnit;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import static juloo.keyboard2.Pointers.*;
import static juloo.keyboard2.TestUtils.key;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
public class ShiftTest implements Pointers.IPointerEventHandler
{
  private static final KeyboardData.Key SHIFT_KEY = center(KeyValue.SHIFT);
  private static final KeyboardData.Key LETTER = center(key("a"));
  private static final KeyboardData.Key CTRL = center(key("ctrl"));
  private SharedPreferences prefs;
  private Config config;
  private Pointers pointers;
  private KeyValue released;

  @Before public void setUp()
  {
    Context context = RuntimeEnvironment.getApplication();
    prefs = context.getSharedPreferences("shift_test", Context.MODE_PRIVATE);
    prefs.edit().putInt("version", 4).commit();
    Config.initGlobalConfig(prefs, context.getResources(), false, null);
    config = Config.globalConfig();
    pointers = new Pointers(this, config);
  }

  @Test public void unsetPreferenceEnablesDoubleTap()
  {
    assertFalse(prefs.contains("lock_double_tap"));
    tap(SHIFT_KEY);
    advance(50);
    tap(SHIFT_KEY);
    assertLocked();
  }

  @Test public void savedOptOutDisablesDoubleTapButNotHold()
  {
    prefs.edit().putBoolean("lock_double_tap", false).commit();
    config.refresh(RuntimeEnvironment.getApplication().getResources(), false, null);
    tap(SHIFT_KEY);
    advance(50);
    tap(SHIFT_KEY);
    assertOff();
    holdShift();
    assertLocked();
  }

  @Test public void singleTapCapitalizesOnlyTheNextLetter()
  {
    tap(SHIFT_KEY);
    assertLatched();
    tap(LETTER);
    assertEquals(key("A"), released);
    assertOff();
    tap(LETTER);
    assertEquals(key("a"), released);
  }

  @Test public void separatedTapUnlatchesRatherThanLocks()
  {
    config.double_tap_lock_shift = true;
    tap(SHIFT_KEY);
    assertLatched();
    advance(501);
    tap(SHIFT_KEY);
    assertOff();
  }

  @Test public void doubleTapWindowRunsFromFirstUpToSecondDown()
  {
    config.double_tap_lock_shift = true;
    tap(SHIFT_KEY);
    advance(500);
    tap(SHIFT_KEY);
    assertLocked();
    tap(LETTER);
    assertLocked();
    tap(SHIFT_KEY);
    assertOff();
  }

  @Test public void twoHundredMillisecondPressesStillCountAsTaps()
  {
    down(SHIFT_KEY);
    advance(200);
    up(false);
    advance(50);
    down(SHIFT_KEY);
    advance(200);
    up(false);
    assertLocked();
  }

  @Test public void secondPressTooLongForATapUnlatches()
  {
    config.double_tap_lock_shift = true;
    tap(SHIFT_KEY);
    advance(50);
    down(SHIFT_KEY);
    advance(201);
    up(false);
    assertOff();
  }

  @Test public void firstPressTooLongForATapDoesNotArmDoubleTap()
  {
    config.double_tap_lock_shift = true;
    down(SHIFT_KEY);
    advance(201);
    up(false);
    assertLatched();
    advance(50);
    tap(SHIFT_KEY);
    assertOff();
  }

  @Test public void holdWhileManuallyLatchedLocksEvenWithDoubleTapOff()
  {
    config.double_tap_lock_shift = false;
    tap(SHIFT_KEY);
    assertLatched();
    holdShift();
    assertLocked();
  }

  @Test public void firstTapClearsAutocapAndSecondLocksShift()
  {
    config.double_tap_lock_shift = true;
    pointers.set_fake_pointer_state(SHIFT_KEY, KeyValue.SHIFT, true, false);
    tap(SHIFT_KEY);
    assertOff();
    advance(50);
    tap(SHIFT_KEY);
    assertLocked();
    pointers.set_fake_pointer_state(SHIFT_KEY, KeyValue.SHIFT, false, false);
    assertLocked();
    tap(SHIFT_KEY);
    assertOff();
    tap(SHIFT_KEY);
    assertLatched();
  }

  @Test public void interveningLetterBreaksDoubleTapFromAutocap()
  {
    pointers.set_fake_pointer_state(SHIFT_KEY, KeyValue.SHIFT, true, false);
    tap(SHIFT_KEY);
    tap(LETTER);
    assertEquals(key("a"), released);
    tap(SHIFT_KEY);
    assertLatched();
  }

  @Test public void holdingShiftCanLockFromAutocap()
  {
    pointers.set_fake_pointer_state(SHIFT_KEY, KeyValue.SHIFT, true, false);
    holdShift();
    assertLocked();
    pointers.set_fake_pointer_state(SHIFT_KEY, KeyValue.SHIFT, false, false);
    assertLocked();
  }

  @Test public void otherModifierTapBreaksDoubleTapWithoutClearingShiftLatch()
  {
    config.double_tap_lock_shift = true;
    tap(SHIFT_KEY);
    tap(CTRL);
    assertLatched();
    advance(50);
    tap(SHIFT_KEY);
    assertOff();
  }

  @Test public void cancelledSecondTapDoesNotArmAnotherTap()
  {
    config.double_tap_lock_shift = true;
    tap(SHIFT_KEY);
    advance(50);
    down(SHIFT_KEY);
    up(true);
    assertLatched();
    tap(SHIFT_KEY);
    assertOff();
  }

  @Test public void swipeOnShiftDoesNotCountAsFirstTap()
  {
    config.double_tap_lock_shift = true;
    down(SHIFT_KEY);
    pointers.onTouchMove(50 + config.swipe_dist_px + 1, 50, 0);
    up(false);
    assertLatched();
    advance(50);
    tap(SHIFT_KEY);
    assertOff();
  }

  @Test public void swipeOnSecondPressDoesNotLock()
  {
    config.double_tap_lock_shift = true;
    tap(SHIFT_KEY);
    advance(50);
    down(SHIFT_KEY);
    pointers.onTouchMove(50 + config.swipe_dist_px + 1, 50, 0);
    up(false);
    assertOff();
  }

  @Test public void overlappingShiftTouchesDoNotLock()
  {
    down(SHIFT_KEY);
    advance(20);
    pointers.onTouchDown(50, 50, 1, SHIFT_KEY, SystemClock.uptimeMillis());
    advance(20);
    pointers.onTouchUp(1, 50, 50, false, SystemClock.uptimeMillis());
    up(true); // Remove the first pointer so we can inspect the second.
    assertLatched();
  }

  @Test public void twoTapsWhileAnotherShiftTouchIsDownDoNotLock()
  {
    down(SHIFT_KEY);
    for (int id = 1; id <= 2; id++)
    {
      advance(20);
      pointers.onTouchDown(50, 50, id, SHIFT_KEY, SystemClock.uptimeMillis());
      advance(20);
      pointers.onTouchUp(id, 50, 50, false, SystemClock.uptimeMillis());
    }
    up(true);
    assertOff();
  }

  @Test public void otherInputDuringSecondPressDoesNotLock()
  {
    config.double_tap_lock_shift = true;
    tap(SHIFT_KEY);
    advance(50);
    down(SHIFT_KEY);
    pointers.onTouchDown(100, 50, 1, CTRL, SystemClock.uptimeMillis());
    pointers.onTouchUp(1, 100, 50, false, SystemClock.uptimeMillis());
    up(false);
    assertOff();
  }

  private static KeyboardData.Key center(KeyValue value)
  {
    return new KeyboardData.Key(new KeyValue[] { value, null, null, null, null,
        null, null, null, null }, null, 0, 1, 0, null, KeyboardData.Key.Role.Normal);
  }

  private void advance(long ms)
  {
    shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
  }

  private void down(KeyboardData.Key key)
  {
    pointers.onTouchDown(50, 50, 0, key, SystemClock.uptimeMillis());
  }

  private void up(boolean cancelled)
  {
    pointers.onTouchUp(0, 50, 50, cancelled, SystemClock.uptimeMillis());
  }

  private void tap(KeyboardData.Key key) { down(key); advance(20); up(false); }
  private void holdShift() { down(SHIFT_KEY); advance(config.longPressTimeout); up(false); }

  private void assertLatched()
  {
    assertEquals(FLAG_P_LATCHED, shiftFlags() & (FLAG_P_LATCHED | FLAG_P_LOCKED));
  }

  private void assertLocked()
  {
    assertTrue(shiftFlags() >= 0);
    assertEquals(FLAG_P_LATCHED | FLAG_P_LOCKED, shiftFlags() & (FLAG_P_LATCHED | FLAG_P_LOCKED));
  }

  private void assertOff() { assertEquals(-1, shiftFlags()); }
  private int shiftFlags() { return pointers.getKeyFlags(KeyValue.SHIFT); }

  @Override public KeyValue modifyKey(KeyValue k, Modifiers mods)
  {
    return KeyModifier.modify_no_modmap(k, mods);
  }

  @Override public HoldPopup openHoldPopup(KeyboardData.Key k, KeyValue center,
      Modifiers mods, float x, float y) { return null; }
  @Override public void onPointerUp(KeyValue k, Modifiers mods) { released = k; }
  @Override public void onPointerDown(KeyValue k, boolean isSwipe) {}
  @Override public void onPointerFlagsChanged(boolean shouldVibrate) {}
  @Override public void onPointerHold(KeyValue k, Modifiers mods, VibratorCompat.Mode mode) {}
}
