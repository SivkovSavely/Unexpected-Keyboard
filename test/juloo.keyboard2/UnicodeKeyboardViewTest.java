package juloo.keyboard2;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.PopupWindow;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28, qualifiers = "en-w360dp-h640dp-port-mdpi")
public class UnicodeKeyboardViewTest implements UnicodeKeyboardView.Listener
{
  private ActivityController<Activity> host;
  private UnicodeKeyboardView keyboard;
  private View footer;
  private final List<String> inserted = new ArrayList<>();

  @Before public void attachKeyboard()
  {
    host = Robolectric.buildActivity(Activity.class).setup();
    footer = new View(host.get());
    keyboard = new UnicodeKeyboardView(new ContextThemeWrapper(host.get(), R.style.Light), footer, this);
    host.get().setContentView(keyboard);
    layout();
  }

  @After public void destroyHost()
  {
    host.pause().stop().destroy();
  }

  @Test public void blockAndPageArrowsStayVisibleAtBoundariesWithoutWrapping()
  {
    assertNotNull(text(keyboard, "Basic Latin"));
    assertNotNull(key("U+0000"));
    assertFalse(control("Previous block").isEnabled());
    assertFalse(control("Previous page").isEnabled());
    tap(control("Previous block"));
    tap(control("Previous page"));
    assertNotNull(key("U+0000"));

    // Five Basic Latin pages: 0, 26, 52, 78 and 104.
    for (int page = 0; page < 4; page++)
      tap(control("Next page"));
    assertFalse(control("Next page").isEnabled());
    tap(control("Next page"));
    assertNotNull(key("U+0068"));
    assertNotNull(key("U+007F"));
    tap(control("Next block"));
    assertNotNull(text(keyboard, "Latin-1 Supplement"));
    assertNotNull(key("U+0080"));
    assertFalse(control("Previous page").isEnabled());
    tap(control("Previous block"));
    assertNotNull(key("U+0000"));

    chooseBlock("Basic Latin", "Supplementary Private Use Area-B");
    assertFalse(control("Next block").isEnabled());
    tap(control("Next block"));
    assertNotNull(key("U+100000"));
  }

  @Test public void favoritesSpanThePickerAboveBasicLatinAndExplainHowToAddKeys()
  {
    tap(text(keyboard, "Basic Latin"));
    View favorites = text(keyboard, "Favorites");
    assertNotNull(favorites);
    assertEquals(keyboard.getWidth(), favorites.getWidth());
    assertTrue(boundsInKeyboard(favorites).bottom <= boundsInKeyboard(picker()).top);
    tap(favorites);
    assertEquals(0, codeKeyCount(keyboard));
    assertNotNull(containingText(keyboard, "Long press"));
    assertFalse(control("Next page").isEnabled());
    tap(control("Next block"));
    assertNotNull(key("U+0000"));
  }

  @Test public void popupStarPersistsSupplementaryCharacterSeparatelyFromSettings()
  {
    chooseBlock("Basic Latin", "Emoticons");
    android.content.SharedPreferences settings = DirectBootAwarePreferences.get_protected_prefs(host.get());
    java.util.Map<String, ?> before = settings.getAll();
    TextView star = popupStar("U+1F600", "Add to favorites");
    assertEquals("\u2606", star.getText().toString());
    assertEquals(0xFFFFFFFF, star.getCurrentTextColor());
    assertTrue(star.performClick());
    assertEquals("\u2605", star.getText().toString());
    assertEquals(0xFFFFD700, star.getCurrentTextColor());
    assertEquals(before, settings.getAll());
    assertTrue(inserted.isEmpty());

    keyboard = new UnicodeKeyboardView(keyboard.getContext(), new View(host.get()), this);
    host.get().setContentView(keyboard);
    layout();
    tap(text(keyboard, "Basic Latin"));
    tap(text(keyboard, "Favorites"));
    tap(key("U+1F600"));
    assertEquals(Collections.singletonList("\uD83D\uDE00"), inserted);
    assertTrue(popupStar("U+1F600", "Remove from favorites").performClick());
    assertEquals(0, codeKeyCount(keyboard));
    assertNotNull(containingText(keyboard, "Long press"));
  }

  @Test public void shiftedFavoritePopupIdentifiesAndRemovesTheSavedLowercaseCharacter()
  {
    for (int page = 0; page < 3; page++)
      tap(control("Next page"));
    assertTrue(popupStar("U+0061", "Add to favorites").performClick());
    tap(text(keyboard, "Basic Latin"));
    tap(text(keyboard, "Favorites"));
    keyboard.setShift(true);
    TextView star = popupStar("U+0041", "Remove from favorites");
    PopupWindow popup = shadowOf(RuntimeEnvironment.getApplication()).getLatestPopupWindow();
    assertNotNull(containingText(popup.getContentView(), "U+0061"));
    assertNotNull(containingText(popup.getContentView(), "LATIN SMALL LETTER A"));
    assertTrue(star.performClick());
    assertEquals(0, codeKeyCount(keyboard));
    assertEquals("", DirectBootAwarePreferences.get_protected_prefs(host.get(), "unicode_favorites")
        .getString("codepoints", null));
  }

  @Test public void removingOnlyFavoriteOnSecondPageReturnsToFirstPage()
  {
    for (int i = 0; i < 27; i++)
    {
      if (i == 26)
        tap(control("Next page"));
      assertTrue(popupStar(UnicodeData.notation(i), "Add to favorites").performClick());
      keyboard.closeOverlays();
    }
    tap(text(keyboard, "Basic Latin"));
    tap(text(keyboard, "Favorites"));
    assertEquals(26, codeKeyCount(keyboard));
    tap(control("Next page"));
    assertEquals(1, codeKeyCount(keyboard));
    assertTrue(popupStar("U+001A", "Remove from favorites").performClick());
    assertEquals(26, codeKeyCount(keyboard));
    assertFalse(control("Previous page").isEnabled());
    assertFalse(control("Next page").isEnabled());
  }

  private TextView popupStar(String code, String description)
  {
    gesture(key(code), true);
    PopupWindow popup = shadowOf(RuntimeEnvironment.getApplication()).getLatestPopupWindow();
    View star = find(popup.getContentView(), v -> hasDescription(v, description));
    assertNotNull(description, star);
    return (TextView)star;
  }

  @Test public void keysKeepTheirTenColumnGeometryOnAnIncompletePage()
  {
    assertEquals(26, codeKeyCount(keyboard));
    View first = key("U+0000");
    View tenth = key("U+0009");
    View eleventh = key("U+000A");
    View previous = control("Previous page");
    View thirdRowFirst = key("U+0014");
    View next = control("Next page");
    assertEquals(tenth.getTop(), first.getTop());
    assertEquals(first.getLeft(), eleventh.getLeft());
    assertTrue(boundsInKeyboard(previous).left >= keyboard.getWidth() * .15f);
    assertTrue(previous.getLeft() < thirdRowFirst.getLeft());
    assertTrue(thirdRowFirst.getLeft() < next.getLeft());
    assertTrue(boundsInKeyboard(next).right <= keyboard.getWidth() * .85f);
    assertEquals(previous.getTop(), thirdRowFirst.getTop());

    for (int page = 0; page < 4; page++)
      tap(next);
    assertEquals(24, codeKeyCount(keyboard));
    assertEquals(first.getWidth(), key("U+0068").getWidth());
    assertEquals(thirdRowFirst.getLeft(), key("U+007C").getLeft());
    assertSame(next, control("Next page"));
    assertTrue(boundsInKeyboard(next).right <= keyboard.getWidth() * .85f);
  }

  @Test public void pickerTakesOverTheBodyAndScrollsInRowMajorOrderEvenInRtl()
  {
    ((View)keyboard.getParent()).setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    layout();
    int keyboardHeight = keyboard.getHeight();
    View header = text(keyboard, "Basic Latin");
    tap(header);
    GridView blocks = picker();
    assertEquals(2, blocks.getNumColumns());
    assertFalse(blocks.isVerticalScrollBarEnabled());
    assertEquals(keyboard.getWidth(), blocks.getWidth());
    Rect headerBounds = boundsInKeyboard(header);
    Rect listBounds = boundsInKeyboard(blocks);
    assertTrue(listBounds.top >= headerBounds.bottom);
    assertEquals(keyboardHeight, listBounds.bottom);
    assertEquals(keyboardHeight, keyboard.getHeight());
    assertNull(find(keyboard, v -> startsWithDescription(v, "U+0000")));
    assertFalse(footer.isShown());

    View first = blocks.getChildAt(0);
    View second = blocks.getChildAt(1);
    View third = blocks.getChildAt(2);
    assertNotNull(text(first, "Basic Latin"));
    assertNotNull(text(second, "Latin-1 Supplement"));
    assertNotNull(text(third, "Latin Extended-A"));
    assertTrue(first.getLeft() < second.getLeft());
    assertEquals(first.getTop(), second.getTop());
    assertEquals(first.getLeft(), third.getLeft());
    assertTrue(first.getTop() < third.getTop());
    assertNotNull(find(first, v -> v instanceof TextView
        && ((TextView)v).getText().toString().replace(" ", "").contains("!\"#")));

    blocks.scrollListBy(blocks.getHeight());
    assertTrue(blocks.getFirstVisiblePosition() > 0);
    tap(header);
    assertNull(find(keyboard, v -> v instanceof GridView));
    tap(header);
    blocks = picker();
    blocks.performItemClick(blocks.getChildAt(1), 1, blocks.getItemIdAtPosition(1));
    layout();
    assertNotNull(text(keyboard, "Latin-1 Supplement"));
    assertNotNull(key("U+0080"));
    assertNull(find(keyboard, v -> v instanceof GridView));
  }

  @Test public void blockCellsKeepThePreviewAtTheEndOfOneCompactLine()
  {
    tap(text(keyboard, "Basic Latin"));
    ViewGroup cell = (ViewGroup)picker().getChildAt(0);
    TextView title = (TextView)cell.getChildAt(0);
    TextView preview = (TextView)cell.getChildAt(1);
    assertEquals(1, title.getMaxLines());
    assertEquals(1, preview.getMaxLines());
    assertEquals(title.getBaseline() + title.getTop(), preview.getBaseline() + preview.getTop());
    assertTrue(preview.getLeft() >= title.getRight());
    assertTrue(preview.getRight() <= cell.getWidth() - cell.getPaddingRight());
    assertTrue("cell=" + cell.getHeight() + ", title=" + title.getHeight()
        + ", preview=" + preview.getHeight() + ", density="
        + keyboard.getResources().getDisplayMetrics().density, cell.getHeight() < 56);
    assertEquals("!\"#", preview.getText().toString().replace(" ", ""));
  }

  @Test public void blockHeaderIsShorterThanTheCharacterAndSpaceRows()
  {
    View header = text(keyboard, "Basic Latin");
    View firstKey = key("U+0000");
    assertTrue(header.getHeight() < firstKey.getHeight());
    assertTrue(header.getHeight() < boundsInKeyboard(footer).bottom - boundsInKeyboard(control("Next page")).bottom);
    assertEquals(keyboard.getWidth(), footer.getWidth());
  }

  @Test public void touchAtPageArrowReachesTheThirdRowFromTheKeyboardRoot()
  {
    View target = control("Next page");
    int x = target.getWidth() / 2;
    int y = target.getHeight() / 2;
    for (View v = target; v != keyboard; )
    {
      View parent = (View)v.getParent();
      x += v.getLeft() - parent.getScrollX();
      y += v.getTop() - parent.getScrollY();
      v = parent;
    }
    long down = SystemClock.uptimeMillis();
    touch(keyboard, down, MotionEvent.ACTION_DOWN, x, y);
    touch(keyboard, down, MotionEvent.ACTION_UP, x, y);
    shadowOf(Looper.getMainLooper()).idle();
    assertNotNull(key("U+001A"));
    assertNull(find(keyboard, v -> startsWithDescription(v, "U+0000,")));
  }

  @Test public void longPressShowsShiftedDetailsWithoutConsumingShiftOrInserting()
  {
    for (int page = 0; page < 3; page++)
      tap(control("Next page"));
    View lower = key("U+0061");
    assertEquals("a", ((TextView)lower).getText().toString());
    keyboard.setShift(true);
    assertEquals("A", ((TextView)lower).getText().toString());
    gesture(lower, true);

    PopupWindow popup = shadowOf(RuntimeEnvironment.getApplication()).getLatestPopupWindow();
    assertNotNull(popup);
    assertTrue(popup.isShowing());
    assertFalse(popup.isFocusable());
    assertNotNull(containingText(popup.getContentView(), "U+0041"));
    assertNotNull(containingText(popup.getContentView(), "LATIN CAPITAL LETTER A"));
    assertNotNull(containingText(popup.getContentView(), "Uppercase Letter"));
    assertTrue(inserted.isEmpty());
    popup.dismiss();
    tap(lower);
    keyboard.setShift(false);
    tap(lower);
    assertEquals(Arrays.asList("A", "a"), inserted);
  }

  @Test public void insertsLiteralControlAndSupplementaryTextButNotASurrogate()
  {
    assertEquals("NUL", ((TextView)key("U+0000")).getText().toString());
    assertEquals("HT", ((TextView)key("U+0009")).getText().toString());
    tap(key("U+0000"));
    chooseBlock("Basic Latin", "High Surrogates");
    tap(key("U+D800"));
    assertEquals(Collections.singletonList("\u0000"), inserted);
    gesture(key("U+D800"), true);
    PopupWindow popup = shadowOf(RuntimeEnvironment.getApplication()).getLatestPopupWindow();
    assertNotNull(popup);
    assertNotNull(containingText(popup.getContentView(), "U+D800"));
    assertEquals(Collections.singletonList("\u0000"), inserted);
    popup.dismiss();
    chooseBlock("High Surrogates", "Emoticons");
    tap(key("U+1F600"));
    assertEquals(Arrays.asList("\u0000", "\uD83D\uDE00"), inserted);
  }

  @Test public void reattachingTheSameViewClosesThePickerAndKeepsThePage()
  {
    tap(control("Next block"));
    tap(control("Next page"));
    tap(text(keyboard, "Latin-1 Supplement"));
    assertNotNull(picker());
    host.get().setContentView(new View(host.get()));
    host.get().setContentView(keyboard);
    layout();
    assertNull(find(keyboard, v -> v instanceof GridView));
    assertNotNull(text(keyboard, "Latin-1 Supplement"));
    assertNotNull(key("U+009A"));
  }

  @Test public void searchTypesLocallyAndJumpsToTheExactCharacterWithoutInserting() throws Exception
  {
    int normalHeight = keyboard.getHeight();
    View searchButton = control("Search Unicode");
    assertTrue(boundsInKeyboard(searchButton).right <= boundsInKeyboard(control("Next block")).left);
    tap(searchButton);
    assertTrue(keyboard.getHeight() > normalHeight);
    assertFalse(footer.isShown());
    EditText query = keyboard.findViewById(R.id.unicode_search_query);
    assertFalse(query.getShowSoftInputOnFocus());
    for (String value : Arrays.asList("U+", "1", "f", "6", "4", "f"))
      tap(text(keyboard, value));
    assertEquals("U+1f64f", query.getText().toString());
    awaitSearchResult("U+1F64F,").performClick();
    layout();
    assertEquals(normalHeight, keyboard.getHeight());
    assertTrue(footer.isShown());
    assertNotNull(text(keyboard, "Emoticons"));
    View target = key("U+1F64F");
    assertTrue(target.isActivated());
    assertTrue(inserted.isEmpty());
    shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS);
    assertFalse(target.isActivated());
  }

  @Test public void searchPagesManyResultsAndClosingPreservesTheCurrentUnicodePage() throws Exception
  {
    tap(control("Next page"));
    tap(control("Search Unicode"));
    EditText query = keyboard.findViewById(R.id.unicode_search_query);
    query.setText("latin");
    View next = control("Next results");
    shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS);
    for (long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        !next.isEnabled() && System.nanoTime() < end; )
    {
      Thread.sleep(5);
      shadowOf(Looper.getMainLooper()).idle();
    }
    assertFalse(control("Previous results").isEnabled());
    assertTrue(next.isEnabled());
    assertTrue(next.performClick());
    assertTrue(control("Previous results").isEnabled());
    assertNotNull(containingText(keyboard, "9-16 of "));
    tap(control("Close Unicode search"));
    assertNotNull(key("U+001A"));
    assertFalse(query.isShown());
    assertTrue(inserted.isEmpty());
  }

  private View awaitSearchResult(String prefix) throws InterruptedException
  {
    shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS);
    for (long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5); System.nanoTime() < end; )
    {
      shadowOf(Looper.getMainLooper()).idle();
      View result = find(keyboard, v -> startsWithDescription(v, prefix));
      if (result != null)
      {
        layout();
        return result;
      }
      Thread.sleep(5);
    }
    throw new AssertionError("Search result missing: " + prefix);
  }

  private void chooseBlock(String current, String target)
  {
    tap(text(keyboard, current));
    GridView blocks = picker();
    for (int i = 0; i < blocks.getCount(); i++)
    {
      UnicodeData.Block block = (UnicodeData.Block)blocks.getItemAtPosition(i);
      if (block.name.equals(target))
      {
        blocks.performItemClick(null, i, blocks.getItemIdAtPosition(i));
        layout();
        return;
      }
    }
    fail("Block not found: " + target);
  }

  private GridView picker()
  {
    GridView grid = (GridView)find(keyboard, v -> v instanceof GridView);
    assertNotNull(grid);
    return grid;
  }

  private View control(String name)
  {
    View view = find(keyboard, v -> hasDescription(v, name));
    assertNotNull(name, view);
    return view;
  }

  private View key(String code)
  {
    View view = find(keyboard, v -> startsWithDescription(v, code + ","));
    assertNotNull(code, view);
    return view;
  }

  private static boolean startsWithDescription(View view, String prefix)
  {
    CharSequence desc = view.getContentDescription();
    return desc != null && desc.toString().startsWith(prefix);
  }

  private static boolean hasDescription(View view, String description)
  {
    return description.contentEquals(view.getContentDescription() == null
        ? "" : view.getContentDescription());
  }

  private static int codeKeyCount(View view)
  {
    if (view.getVisibility() != View.VISIBLE)
      return 0;
    int count = startsWithDescription(view, "U+") ? 1 : 0;
    if (view instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup)view).getChildCount(); i++)
        count += codeKeyCount(((ViewGroup)view).getChildAt(i));
    return count;
  }

  private static View text(View root, String text)
  {
    return find(root, view -> view instanceof TextView
        && text.contentEquals(((TextView)view).getText()));
  }

  private static View containingText(View root, String text)
  {
    return find(root, view -> view instanceof TextView
        && ((TextView)view).getText().toString().contains(text));
  }

  private static View find(View view, Predicate<View> match)
  {
    if (view.getVisibility() != View.VISIBLE)
      return null;
    if (match.test(view))
      return view;
    if (view instanceof ViewGroup)
    {
      ViewGroup group = (ViewGroup)view;
      for (int i = 0; i < group.getChildCount(); i++)
      {
        View found = find(group.getChildAt(i), match);
        if (found != null)
          return found;
      }
    }
    return null;
  }

  private void layout()
  {
    keyboard.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.AT_MOST));
    keyboard.layout(0, 0, keyboard.getMeasuredWidth(), keyboard.getMeasuredHeight());
  }

  private void tap(View target)
  {
    gesture(target, false);
    layout();
  }

  private void gesture(View target, boolean hold)
  {
    assertNotNull(target);
    long down = SystemClock.uptimeMillis();
    touch(target, down, MotionEvent.ACTION_DOWN, target.getWidth() / 2, target.getHeight() / 2);
    if (hold)
      shadowOf(Looper.getMainLooper()).idleFor(ViewConfiguration.getLongPressTimeout() + 100,
          TimeUnit.MILLISECONDS);
    touch(target, down, MotionEvent.ACTION_UP, target.getWidth() / 2, target.getHeight() / 2);
    shadowOf(Looper.getMainLooper()).idle();
  }

  private Rect boundsInKeyboard(View view)
  {
    Rect bounds = new Rect(0, 0, view.getWidth(), view.getHeight());
    keyboard.offsetDescendantRectToMyCoords(view, bounds);
    return bounds;
  }

  private void touch(View target, long down, int action, int x, int y)
  {
    MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
        x, y, 0);
    target.dispatchTouchEvent(event);
    event.recycle();
  }

  @Override public void insert(String text) { inserted.add(text); }
  @Override public void clearShift() { keyboard.setShift(false); }
}
