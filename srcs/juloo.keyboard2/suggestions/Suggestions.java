package juloo.keyboard2.suggestions;

import android.os.Handler;
import android.os.Looper;
import java.util.Arrays;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import juloo.cdict.Cdict;
import juloo.keyboard2.Config;

/** Only the main thread owns the visible candidates. Workers receive a snapshot. */
public final class Suggestions
{
  private static final Executor SEARCH = Executors.newSingleThreadExecutor();
  private final Handler main = new Handler(Looper.getMainLooper());
  private final Callback callback;
  private final Config config;
  private KeyGeometry geometry;
  private boolean started;
  private volatile int generation;
  private String query;
  private Cdict dictionary;
  private FutureTask<String[]> pending;

  public static final int MAX_COUNT = 3;
  public final String[] suggestions = new String[MAX_COUNT];
  public int count;
  public String emoji_suggestion;

  public Suggestions(Callback c, Config conf)
  {
    callback = c;
    config = conf;
  }

  public void setGeometry(KeyGeometry value)
  {
    geometry = value;
    clear();
  }

  public boolean active()
  {
    return started && geometry != null && config.current_dictionary != null
        && config.suggestions_enabled && config.editor_config.should_show_candidates_view;
  }

  public void started() { started = true; clear(); }
  public void finished() { started = false; clear(); }

  private void clear()
  {
    generation++;
    pending = null;
    query = null;
    dictionary = null;
    count = 0;
    Arrays.fill(suggestions, null);
    emoji_suggestion = null;
    callback.set_suggestions(this);
  }

  public void currently_typed_word(String word)
  {
    clear();
    if (!active() || word.codePointCount(0, word.length()) < 2) return;
    int id = generation;
    KeyGeometry keys = geometry;
    Cdict dict = config.current_dictionary, emoji = config.emoji_dictionary;
    dictionary = dict;
    query = word;
    pending = new FutureTask<>(() -> {
      String[] words = WordSearch.find(new NativeLexicon(dict), keys, word, MAX_COUNT,
          () -> id != generation);
      if (id == generation)
      {
        String symbol = queryEmoji(emoji, word);
        main.post(() -> {
          if (id != generation || !active() || config.current_dictionary != dict) return;
          pending = null;
          publish(words);
          emoji_suggestion = symbol;
          callback.set_suggestions(this);
        });
      }
      return words;
    });
    SEARCH.execute(pending);
  }

  private void publish(String[] words)
  {
    count = words.length;
    System.arraycopy(words, 0, suggestions, 0, count);
  }

  /** Space may arrive before the main-loop delivery. Never wait indefinitely
      for an editor action: a slow query falls back to literal Space. */
  public void awaitCompletion()
  {
    if (pending == null) return;
    try { publish(pending.get(12, TimeUnit.MILLISECONDS)); }
    catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    catch (ExecutionException | TimeoutException e) { /* No safe correction. */ }
  }

  /** Views keep the actual result object, not just its spelling. */
  public boolean is_current(String word, String candidate)
  {
    if (!active() || dictionary != config.current_dictionary || !word.equals(query)
        || candidate == null) return false;
    for (int i = 0; i < count; i++)
      if (suggestions[i] == candidate) return true;
    return emoji_suggestion == candidate;
  }

  private static String queryEmoji(Cdict dict, String word)
  {
    if (dict == null || word.length() < 3) return null;
    Cdict.Result r = dict.find(NativeLexicon.alias(word));
    if (r.found) return dict.word(r.index);
    int[] suffix = dict.suffixes(r, 1);
    return suffix.length == 0 ? null : dict.word(suffix[0]);
  }

  public interface Callback { void set_suggestions(Suggestions suggestions); }
}
