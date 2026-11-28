package juloo.keyboard2;

import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class LayoutReorderTest
{
  private static final String PORTRAIT = "current_layout_portrait";
  private static final String LANDSCAPE = "current_layout_landscape";
  private static final List<Integer> ORDER = Arrays.asList(2, 0, 1);
  private static final String LAYOUTS = "[\"b\",\"a\",\"a\"]";

  @Test
  public void applyUsesLiveImeIndicesInsteadOfStaleSettingsCopies()
  {
    SharedPreferences settings = preferences();
    SharedPreferences ime = preferences();
    settings.edit().putInt(PORTRAIT, 0).putInt(LANDSCAPE, 2).apply();
    ime.edit().putInt(PORTRAIT, 2).putInt(LANDSCAPE, 1).apply();

    DirectBootAwarePreferences.save_reordered_layouts(settings, ime, LAYOUTS, ORDER);

    assertEquals(0, ime.getInt(PORTRAIT, -1));
    assertEquals(2, ime.getInt(LANDSCAPE, -1));
    assertEquals(LAYOUTS, ime.getString("layouts", null));
    assertEquals(LAYOUTS, settings.getString("layouts", null));

    ime.edit().putInt(PORTRAIT, 2).putInt(LANDSCAPE, 1).apply();
    DirectBootAwarePreferences.copy_shared_preferences(settings, ime, false);
    assertEquals(2, ime.getInt(PORTRAIT, -1));
    assertEquals(1, ime.getInt(LANDSCAPE, -1));
  }

  @Test
  public void applyPreservesEffectiveFirstLayoutWhenStoredIndexIsInvalidOrMissing()
  {
    SharedPreferences prefs = preferences();
    prefs.edit().putInt(PORTRAIT, 3).apply();

    DirectBootAwarePreferences.save_reordered_layouts(prefs, prefs, LAYOUTS, ORDER);

    assertEquals(1, prefs.getInt(PORTRAIT, -1));
    assertEquals(1, prefs.getInt(LANDSCAPE, -1));
    assertEquals(LAYOUTS, prefs.getString("layouts", null));
  }

  @Test
  public void firstMigrationSeedsMissingIndicesWithoutOverwritingLiveOnes()
  {
    SharedPreferences settings = preferences();
    SharedPreferences ime = preferences();
    settings.edit().putInt(PORTRAIT, 2).putInt(LANDSCAPE, 1).apply();
    ime.edit().putInt(PORTRAIT, 0).apply();

    DirectBootAwarePreferences.copy_shared_preferences(settings, ime, true);

    assertEquals(0, ime.getInt(PORTRAIT, -1));
    assertEquals(1, ime.getInt(LANDSCAPE, -1));
  }

  // The JVM Android stubs do not provide an in-memory SharedPreferences store.
  public static SharedPreferences preferences()
  {
    Map<String, Object> values = new HashMap<>();
    ClassLoader loader = LayoutReorderTest.class.getClassLoader();
    return (SharedPreferences)Proxy.newProxyInstance(loader,
        new Class<?>[] { SharedPreferences.class }, (prefs, method, args) -> {
          switch (method.getName())
          {
            case "getAll": return new HashMap<>(values);
            case "contains": return values.containsKey(args[0]);
            case "getInt": case "getString": return values.getOrDefault(args[0], args[1]);
            case "edit":
              Map<String, Object> changes = new HashMap<>();
              return Proxy.newProxyInstance(loader,
                  new Class<?>[] { SharedPreferences.Editor.class }, (editor, op, params) -> {
                    switch (op.getName())
                    {
                      case "putInt": case "putString":
                        changes.put((String)params[0], params[1]);
                        return editor;
                      case "remove":
                        changes.put((String)params[0], null);
                        return editor;
                      case "apply":
                        changes.forEach((key, value) -> {
                          if (value == null) values.remove(key);
                          else values.put(key, value);
                        });
                        return null;
                      default: throw new AssertionError(op);
                    }
                  });
            default: throw new AssertionError(method);
          }
        });
  }
}
