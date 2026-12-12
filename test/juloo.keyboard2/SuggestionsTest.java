package juloo.keyboard2.suggestions;

import android.os.Looper;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import juloo.cdict.Cdict;
import juloo.keyboard2.Config;
import juloo.keyboard2.KeyboardData;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 33, shadows = SuggestionsTest.Dictionary.class,
    instrumentedPackages = "juloo.cdict")
public class SuggestionsTest
{
  @Implements(value = Cdict.class, isInAndroidSdk = false)
  public static class Dictionary
  {
    @Implementation protected static void __staticInitializer__() {}
    @Implementation protected Cdict.Result find(String s)
    {
      Cdict.Result r = ReflectionHelpers.callConstructor(Cdict.Result.class);
      ReflectionHelpers.setField(r, "found", s.equals("нет"));
      return r;
    }
    @Implementation protected int[] suffixes(Cdict.Result r, int n) { return new int[0]; }
    @Implementation protected int[] distance(String w, int d, int n) { return new int[0]; }
    @Implementation protected String word(int i) { return new String("нет"); }
    @Implementation protected int freq(int i) { return 12; }
  }

  private Config config;
  private Suggestions results;
  private KeyGeometry geometry;

  private Cdict dictionary()
  {
    return org.robolectric.shadow.api.Shadow.newInstanceOf(Cdict.class);
  }

  @Before public void setup()
  {
    android.app.Application app = RuntimeEnvironment.getApplication();
    Config.initGlobalConfig(app.getSharedPreferences("suggestions_test", 0), app.getResources(), false, null);
    config = Config.globalConfig();
    config.suggestions_enabled = config.editor_config.should_show_candidates_view = true;
    config.current_dictionary = dictionary();
    geometry = KeyGeometry.from(KeyboardData.UNICODE_LAYOUT, 1, 1);
    results = new Suggestions(s -> {}, config);
    results.setGeometry(geometry);
    results.started();
  }

  // Finish the worker but deliberately leave the main-loop delivery queued.
  private void pending() throws Exception
  {
    results.currently_typed_word("нте");
    FutureTask<?> task = ReflectionHelpers.getField(results, "pending");
    task.get(5, TimeUnit.SECONDS);
  }

  @Test public void spaceCanAcceptBeforeUiDelivery() throws Exception
  {
    pending();
    results.awaitCompletion();
    String candidate = results.suggestions[0];
    assertEquals("нет", candidate);
    assertTrue(results.is_current("нте", candidate));
    assertFalse(results.is_current("нте", new String(candidate)));
    results.currently_typed_word("");
    shadowOf(Looper.getMainLooper()).idle();
    assertFalse(results.is_current("нте", candidate));
    assertEquals(0, results.count);
  }

  @Test public void staleWorkerCannotCrossLayoutDictionaryModeOrSession() throws Exception
  {
    for (Runnable invalidate : new Runnable[] { () -> results.setGeometry(geometry),
        () -> config.current_dictionary = dictionary(), () -> results.setGeometry(null),
        () -> { results.finished(); results.started(); } })
    {
      results.setGeometry(geometry);
      pending();
      invalidate.run();
      shadowOf(Looper.getMainLooper()).idle();
      assertEquals(0, results.count);
    }
    pending();
    shadowOf(Looper.getMainLooper()).idle();
    assertEquals("нет", results.suggestions[0]);
  }
}
