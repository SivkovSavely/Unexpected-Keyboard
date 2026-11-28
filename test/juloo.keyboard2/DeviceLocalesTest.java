package juloo.keyboard2;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import static org.junit.Assert.*;

public class DeviceLocalesTest
{
  @Test public void pickerHasNoPerLanguageEntries() throws Exception
  {
    assertEquals(0, DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(new File("res/xml/method.xml")).getElementsByTagName("subtype").getLength());
  }

  @Test public void exactRegionalMatchesKeepTheirMetadataAndSystemOrder() throws Exception
  {
    DeviceLocales locales = resolve(false, "en-US", "ru-RU", "sk-SK");
    assertEquals("latn_qwerty_us", locales.default_.default_layout);
    assertEquals("en-US", locales.dictionary_pref_tag());
    assertEquals(3, locales.locales.size());
    assertEquals("en_US", locales.locales.get(0).dictionary);
    assertEquals("ru", locales.locales.get(1).dictionary);
    assertEquals("sk", locales.locales.get(2).dictionary);
    assertTrue(locales.extra_keys()._ks.stream()
        .anyMatch(k -> k.kv.equals(KeyValue.getKeyByName("accent_caron"))));
    assertEquals("latn_azerty_be", resolve(false, "de-BE").default_.default_layout);
  }

  @Test public void regionalFallbackWinsBeforeTryingTheNextSystemLanguage() throws Exception
  {
    DeviceLocales locales = resolve(false, "de-LU", "sk-SK", "de-DE");
    assertEquals("de-DE", locales.dictionary_pref_tag());
    assertEquals("latn_qwertz_de", locales.default_.default_layout);
    assertEquals(2, locales.locales.size());
    assertEquals("en", resolve(false, "en-NZ").dictionary_pref_tag());
  }

  @Test public void hebrewAliasesUseTheHebrewLayoutAndKeepTheirDictionary() throws Exception
  {
    for (String tag : new String[] {"he", "iw"})
    {
      DeviceLocales locales = resolve(false, tag);
      assertEquals(tag, "hebr_1_il", locales.default_.default_layout);
      assertEquals(tag, "iw", locales.default_.dictionary);
      assertEquals(tag, "iw", locales.dictionary_pref_tag());
    }
    DeviceLocales regional = resolve(false, "he-IL");
    assertEquals("hebr_1_il", regional.default_.default_layout);
    assertEquals("he", regional.default_.dictionary);
    assertEquals("he-IL", regional.dictionary_pref_tag());
  }

  @Test public void skipsUnmatchedAndAmbiguousLanguages() throws Exception
  {
    assertNull(resolve(false, "ja-JP", "tly-RU", "nl-NL").default_);
    assertEquals("sk-SK", resolve(false, "ja-JP", "sk-SK").dictionary_pref_tag());
    assertEquals("", resolve(false, "ja-JP").dictionary_pref_tag());
  }

  @Test public void keepsTheLegacyPre24DictionaryKey() throws Exception
  {
    DeviceLocales locales = resolve(true, "ru-RU");
    assertEquals("cyrl_jcuken_ru", locales.default_.default_layout);
    assertEquals("unknown", locales.dictionary_pref_tag());
  }

  private static DeviceLocales resolve(boolean legacy, String... tags) throws Exception
  {
    List<Locale> ordered = new ArrayList<>();
    for (String tag : tags)
      ordered.add(Locale.forLanguageTag(tag));
    try (FileInputStream in = new FileInputStream("res/raw/device_locales.xml"))
    {
      return DeviceLocales.resolve(DeviceLocales.read_metadata(in), ordered, legacy);
    }
  }
}
