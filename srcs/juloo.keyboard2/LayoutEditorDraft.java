package juloo.keyboard2;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;
import org.xmlpull.v1.XmlPullParser;

/** XML is the saved representation. Keep a DOM for forms and a separate last valid preview. */
final class LayoutEditorDraft
{
  static final int MAX_LENGTH = 120_000;
  static final String[] SLOTS = {"c", "nw", "ne", "sw", "se", "w", "e", "n", "s"};
  interface ParserFactory { XmlPullParser create(); }

  private final ParserFactory parsers;
  private Document document;
  String source, validSource, error;
  KeyboardData preview;

  LayoutEditorDraft(ParserFactory parsers, String source, String lastValid)
  {
    this.parsers = parsers;
    if (lastValid != null && !lastValid.equals(source))
      replaceSource(lastValid);
    replaceSource(source);
  }

  /** Keep source comments and structure, but use the same values the IME reads
      from the binary resource (including AAPT escapes and typed attributes). */
  static String cloneBuiltIn(String source, XmlPullParser compiled) throws Exception
  {
    // This source is a bundled asset, never user-provided XML.
    Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(new InputSource(new StringReader(withoutBom(source))));
    NodeList elements = doc.getElementsByTagName("*");
    int index = 0;
    boolean changed = false;
    for (int token = compiled.next(); token != XmlPullParser.END_DOCUMENT; token = compiled.next())
    {
      if (token != XmlPullParser.START_TAG)
        continue;
      Element element = (Element)elements.item(index++);
      if (element == null || !element.getTagName().equals(compiled.getName()))
        throw new SAXException("Built-in layout source does not match its resource.");
      for (int i = 0; i < compiled.getAttributeCount(); i++)
      {
        String name = compiled.getAttributeName(i);
        String value = compiled.getAttributeValue(i);
        if (!element.hasAttribute(name) || value == null)
          throw new SAXException("Unmatched built-in layout attribute: " + name);
        if (!value.equals(element.getAttribute(name)))
        {
          element.setAttribute(name, value);
          changed = true;
        }
      }
    }
    if (index != elements.getLength())
      throw new SAXException("Built-in layout source does not match its resource.");
    return changed ? serialize(doc) : source;
  }

  private static String withoutBom(String xml)
  {
    return xml.startsWith("\uFEFF") ? xml.substring(1) : xml;
  }

  private static String serialize(Document doc) throws Exception
  {
    StringWriter out = new StringWriter();
    TransformerFactory.newInstance().newTransformer().transform(new DOMSource(doc), new StreamResult(out));
    return out.toString();
  }

  Element root()
  {
    Element root = document == null ? null : document.getDocumentElement();
    return root != null && "keyboard".equals(root.getTagName()) ? root : null;
  }

  /** An oversized legacy source can be shortened in steps, but never grown. */
  static boolean allowsSourceEdit(int previousLength, int newLength)
  {
    return newLength <= MAX_LENGTH || newLength < previousLength;
  }

  void replaceSource(String xml)
  {
    source = xml;
    document = null;
    try
    {
      if (xml.length() > MAX_LENGTH)
        throw new SAXException("The layout is too large (maximum " + MAX_LENGTH + " characters).");
      String input = withoutBom(xml);
      XmlPullParser parser = parser(input);
      // Android's DOM factory does not consistently support a disallow-DOCTYPE feature.
      // Inspect tokens with DTD processing off before handing anything to DOM.
      for (int token = parser.nextToken(); token != XmlPullParser.END_DOCUMENT; token = parser.nextToken())
      {
        if (token == XmlPullParser.DOCDECL)
          throw new SAXException("DOCTYPE is not allowed in keyboard layouts.");
        if (parser.getDepth() > 32)
          throw new SAXException("The XML is nested too deeply.");
      }
      DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
      builder.setEntityResolver((publicId, systemId) -> { throw new SAXException("External entities are not allowed."); });
      builder.setErrorHandler(new DefaultHandler() {
        @Override public void error(SAXParseException e) throws SAXException { throw e; }
        @Override public void fatalError(SAXParseException e) throws SAXException { throw e; }
      });
      document = builder.parse(new InputSource(new StringReader(input)));
      validate(input);
    }
    catch (Exception e) { invalid(e); }
  }

  /** Returns false if the edit would be too large; the previous draft is kept. */
  boolean changed()
  {
    try
    {
      String edited = serialize(document);
      if (edited.length() > MAX_LENGTH)
      {
        replaceSource(source);
        return false;
      }
      source = edited;
      validate(source);
    }
    catch (Exception e) { invalid(e); }
    return true;
  }

  private XmlPullParser parser(String xml) throws Exception
  {
    XmlPullParser parser = parsers.create();
    if (parser.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL))
      parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
    parser.setInput(new StringReader(xml));
    return parser;
  }

  private void validate(String xml) throws Exception
  {
    Element keyboard = root();
    if (keyboard == null)
      throw new SAXException("Expected a <keyboard> root element.");
    numbers(keyboard, "width");
    for (Element row : children(keyboard, "row"))
    {
      numbers(row, "height", "shift", "scale");
      for (Element key : children(row, "key"))
        numbers(key, "width", "shift");
    }
    KeyboardData data = KeyboardData.parse_keyboard(parser(xml), false);
    if (!finite(data.keysWidth) || !finite(data.keysHeight))
      throw new SAXException("Keyboard dimensions are too large.");
    for (KeyboardData.Row row : data.rows)
      if (!finite(row.keysWidth))
        throw new SAXException("Row dimensions are too large, or scale has no positive-width key.");
    preview = data;
    validSource = xml;
    error = null;
  }

  private static void numbers(Element element, String... names) throws SAXException
  {
    for (String name : names)
      if (element.hasAttribute(name))
      {
        try
        {
          if (finite(Float.parseFloat(element.getAttribute(name))))
            continue;
        }
        catch (NumberFormatException ignored) {}
        throw new SAXException("<" + element.getTagName() + ">: " + name + " must be a finite number.");
      }
  }

  private static boolean finite(float n) { return !Float.isNaN(n) && !Float.isInfinite(n); }

  private void invalid(Exception e)
  {
    error = e.getMessage();
    if (e instanceof SAXParseException && ((SAXParseException)e).getLineNumber() > 0)
      error = "Line " + ((SAXParseException)e).getLineNumber() + ": " + error;
    if (error == null || error.isEmpty())
      error = e.getClass().getSimpleName();
  }

  static List<Element> children(Element parent, String tag)
  {
    List<Element> result = new ArrayList<>();
    if (parent != null)
      for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling())
        if (n instanceof Element && (tag == null || tag.equals(n.getNodeName())))
          result.add((Element)n);
    return result;
  }

  static String slotAttribute(Element key, int slot)
  {
    String old = "key" + slot;
    return key.hasAttribute(old) ? old : SLOTS[slot];
  }

  static void move(Element node, List<Element> siblings, int step)
  {
    int to = siblings.indexOf(node) + step;
    Element target = siblings.get(to);
    node.getParentNode().insertBefore(node, step < 0 ? target : target.getNextSibling());
  }
}
