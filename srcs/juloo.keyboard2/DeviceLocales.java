package juloo.keyboard2;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build.VERSION;
import android.os.LocaleList;
import androidx.core.os.LocaleListCompat;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

public final class DeviceLocales
{
  public final List<Loc> locales;
  public final Loc default_;
  private final boolean _legacy;
  private static List<Loc> _metadata;

  public static DeviceLocales load(Context ctx)
  {
    if (_metadata == null)
    {
      try (InputStream in = ctx.getResources().openRawResource(R.raw.device_locales))
      {
        _metadata = read_metadata(in);
      }
      catch (IOException | ParserConfigurationException | SAXException e)
      {
        throw new IllegalStateException("Invalid bundled locale metadata", e);
      }
    }
    // App and editor locales may differ from the device's language settings.
    Configuration config = Resources.getSystem().getConfiguration();
    List<Locale> ordered = new ArrayList<>();
    if (VERSION.SDK_INT >= 24)
    {
      LocaleList system = config.getLocales();
      for (int i = 0; i < system.size(); i++)
        ordered.add(system.get(i));
    }
    else if (config.locale != null)
      ordered.add(config.locale);
    return resolve(_metadata, ordered, VERSION.SDK_INT < 24);
  }

  static List<Loc> read_metadata(InputStream in)
    throws IOException, ParserConfigurationException, SAXException
  {
    NodeList entries = DocumentBuilderFactory.newInstance().newDocumentBuilder()
      .parse(in).getElementsByTagName("locale");
    List<Loc> locs = new ArrayList<>(entries.getLength());
    for (int i = 0; i < entries.getLength(); i++)
      locs.add(new Loc((Element)entries.item(i)));
    return locs;
  }

  static DeviceLocales resolve(List<Loc> metadata, List<Locale> ordered, boolean legacy)
  {
    List<Loc> matches = new ArrayList<>();
    for (Locale locale : ordered)
    {
      Loc match = match_locale(metadata, locale);
      if (match != null && !matches.contains(match))
        matches.add(match);
    }
    return new DeviceLocales(matches, legacy);
  }

  private static Loc match_locale(List<Loc> metadata, Locale requested)
  {
    Loc regional = null;
    Loc fallback = null;
    for (Loc loc : metadata)
    {
      Locale supported = loc.locale;
      if (!requested.getLanguage().equals(supported.getLanguage()))
        continue;
      boolean same_country = requested.getCountry().equals(supported.getCountry());
      if (same_country && requested.getScript().equals(supported.getScript())
          && requested.getVariant().equals(supported.getVariant()))
        return loc;
      if (!supported.getScript().isEmpty() || !supported.getVariant().isEmpty()
          || (!requested.getScript().isEmpty()
            && !LocaleListCompat.matchesLanguageAndScript(requested, supported)))
        continue;
      if (same_country)
        regional = loc;
      if (loc.regional_fallback)
        fallback = loc;
    }
    return regional != null ? regional : fallback;
  }

  /** Keep using the keys written when these locales were IME subtypes. */
  public String dictionary_pref_tag()
  {
    return _legacy ? "unknown" : (default_ != null ? default_.lang_tag : "");
  }

  public ExtraKeys extra_keys()
  {
    List<ExtraKeys> extra_keys = new ArrayList<>();
    for (Loc l : locales)
      extra_keys.add(l.extra_keys);
    return ExtraKeys.merge(extra_keys);
  }

  public static final class Loc
  {
    public final Locale locale;
    public final String lang_tag;
    public final String default_layout;
    public final ExtraKeys extra_keys;
    public final String dictionary; // Might be [null]
    private final boolean regional_fallback;

    private Loc(Element entry)
    {
      lang_tag = entry.getAttribute("tag");
      locale = Locale.forLanguageTag(lang_tag);
      default_layout = entry.getAttribute("default_layout");
      extra_keys = entry.hasAttribute("extra_keys") ?
        ExtraKeys.parse(entry.getAttribute("script"), entry.getAttribute("extra_keys")) :
        ExtraKeys.EMPTY;
      dictionary = entry.hasAttribute("dictionary") ? entry.getAttribute("dictionary") : null;
      regional_fallback = "true".equals(entry.getAttribute("regional_fallback"));
    }
  }

  private DeviceLocales(List<Loc> matches, boolean legacy)
  {
    locales = matches;
    default_ = matches.isEmpty() ? null : matches.get(0);
    _legacy = legacy;
  }
}
