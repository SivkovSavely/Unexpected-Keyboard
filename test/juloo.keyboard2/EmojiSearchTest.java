package juloo.keyboard2;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

public class EmojiSearchTest
{
  private static EmojiSearch search;

  @BeforeClass public static void load() throws IOException
  {
    search = new EmojiSearch(new FileInputStream("assets/emoji_search.tsv"), Emoji::new);
  }

  @Test public void coversKeyboardInOrderWithBothNames() throws IOException
  {
    List<String> keyboard = Files.readAllLines(Paths.get("res/raw/emojis.txt"));
    List<String> rows = Files.readAllLines(Paths.get("assets/emoji_search.tsv"));
    assertEquals(keyboard.indexOf(""), rows.size());
    for (int i = 0; i < rows.size(); i++)
    {
      String[] fields = rows.get(i).split("\t", -1);
      assertEquals(keyboard.get(i), fields[0]);
      assertFalse(fields[1].isEmpty());
      assertFalse(fields[2].isEmpty());
    }
  }

  private static String first(String query)
  {
    return search.find(query).get(0).kv().getString();
  }

  @Test public void exactNamesBeatPrefixesAndKeywords()
  {
    assertEquals("🐈", first("CAT"));
    assertEquals("🐈", first("кошка"));
    assertEquals("🦔", first("ЁЖ"));
    assertEquals("❤️", first("  Red-heart "));
    assertEquals("👩‍💻", first("woman technologist"));
  }

  @Test public void allWordPrefixesRequiredAcrossLanguages()
  {
    assertEquals("🚀", first("космос  rock"));
    assertEquals("🐈", first("pet кошка"));
    assertTrue(search.find("rocket кошка").isEmpty());
    assertTrue(search.find("!!!").isEmpty());
    assertTrue(search.find("").isEmpty());
    List<Emoji> results = search.find("heart");
    assertEquals(results.size(), new HashSet<>(results).size());
  }
}
