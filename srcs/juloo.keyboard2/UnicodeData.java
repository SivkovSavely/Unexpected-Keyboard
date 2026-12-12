package juloo.keyboard2;

import android.content.Context;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Offline Unicode character metadata; independent of the platform's UCD version. */
final class UnicodeData
{
  // Android's asset merger expands ucd.bin.gz and strips the .gz suffix.
  private static final String ASSET = "unicode/ucd.bin";
  private static final int MAGIC = 0x55434431; // UCD1, written by gen_unicode.py.
  private static final int HIDDEN = 0x80;
  private static final int LIMIT = Character.MAX_CODE_POINT + 1;

  // Indexed by Character's category constants, not by platform character data.
  private static final String[] CATEGORY_NAMES = {
    "Unassigned", "Uppercase Letter", "Lowercase Letter", "Titlecase Letter",
    "Modifier Letter", "Other Letter", "Nonspacing Mark", "Enclosing Mark",
    "Spacing Mark", "Decimal Number", "Letter Number", "Other Number",
    "Space Separator", "Line Separator", "Paragraph Separator", "Control", "Format",
    null, "Private Use", "Surrogate", "Dash Punctuation", "Open Punctuation",
    "Close Punctuation", "Connector Punctuation", "Other Punctuation", "Math Symbol",
    "Currency Symbol", "Modifier Symbol", "Other Symbol", "Initial Punctuation",
    "Final Punctuation"
  };

  static final class Block
  {
    final int start, end;
    final String name;

    private Block(int start, int end, String name)
    {
      this.start = start;
      this.end = end;
      this.name = name;
    }
  }

  final List<Block> blocks;
  private final int[] propertyStarts;
  private final byte[] properties;
  private final int[] nameStarts, nameEnds, nameOffsets;
  private final byte[] names;
  private final int[] uppercaseFrom, uppercaseTo;

  private static UnicodeData cached;

  static synchronized UnicodeData load(Context ctx)
  {
    if (cached == null)
    {
      try (InputStream input = ctx.getAssets().open(ASSET))
      {
        cached = new UnicodeData(input);
      }
      catch (IOException e)
      {
        throw new IllegalStateException("Could not load Unicode data", e);
      }
    }
    return cached;
  }

  UnicodeData(InputStream input) throws IOException
  {
    try (DataInputStream in = new DataInputStream(new BufferedInputStream(input)))
    {
      if (in.readInt() != MAGIC)
        throw new IOException("Unrecognized Unicode data format");

      int count = readSize(in, LIMIT);
      List<Block> blockList = new ArrayList<>(count);
      for (int i = 0; i < count; i++)
        blockList.add(new Block(in.readInt(), in.readInt(), in.readUTF()));
      blocks = Collections.unmodifiableList(blockList);

      count = readSize(in, LIMIT);
      propertyStarts = new int[count];
      properties = new byte[count];
      for (int i = 0; i < count; i++)
      {
        propertyStarts[i] = in.readInt();
        properties[i] = in.readByte();
      }

      // Keep names as one ASCII byte pool, decoding only the name requested.
      count = readSize(in, LIMIT);
      nameStarts = new int[count];
      nameEnds = new int[count];
      nameOffsets = new int[count + 1];
      for (int i = 0; i < count; i++)
      {
        nameStarts[i] = in.readInt();
        nameEnds[i] = in.readInt();
        nameOffsets[i] = in.readInt();
      }
      names = new byte[readSize(in, 8 * 1024 * 1024)];
      nameOffsets[count] = names.length;
      in.readFully(names);

      count = readSize(in, LIMIT);
      uppercaseFrom = new int[count];
      uppercaseTo = new int[count];
      for (int i = 0; i < count; i++)
      {
        uppercaseFrom[i] = in.readInt();
        uppercaseTo[i] = in.readInt();
      }
      if (in.read() != -1) // Also read to the gzip trailer to verify its checksum.
        throw new IOException("Unexpected trailing Unicode data");
    }
  }

  private static int readSize(DataInputStream in, int max) throws IOException
  {
    int size = in.readInt();
    if (size <= 0 || size > max)
      throw new IOException("Invalid Unicode data table size");
    return size;
  }

  private static int floorIndex(int[] starts, int cp)
  {
    int i = Arrays.binarySearch(starts, cp);
    return i >= 0 ? i : -i - 2;
  }

  private int categoryCode(int cp)
  {
    return properties[floorIndex(propertyStarts, cp)] & (HIDDEN - 1);
  }

  String name(int cp)
  {
    if (!Character.isValidCodePoint(cp))
      return "Invalid Code Point";
    int i = floorIndex(nameStarts, cp);
    if (i >= 0 && cp <= nameEnds[i])
    {
      int offset = nameOffsets[i];
      int length = nameOffsets[i + 1] - offset;
      // DerivedName uses a trailing '*' to stand for the code point in hex.
      if (names[offset + length - 1] == '*')
        return new String(names, offset, length - 1, StandardCharsets.US_ASCII) + hex(cp);
      return new String(names, offset, length, StandardCharsets.US_ASCII);
    }

    if ((cp >= 0xFDD0 && cp <= 0xFDEF) || (cp & 0xFFFE) == 0xFFFE)
      return "Noncharacter";
    return CATEGORY_NAMES[categoryCode(cp)];
  }

  int nameIntervalCount()
  {
    return nameStarts.length;
  }

  int nameIntervalStart(int index)
  {
    return nameStarts[index];
  }

  int nameIntervalEnd(int index)
  {
    return nameEnds[index];
  }

  String namePattern(int index)
  {
    int start = nameOffsets[index], end = nameOffsets[index + 1];
    return new String(names, start, end - start, StandardCharsets.US_ASCII);
  }

  int blockIndex(int cp)
  {
    if (!Character.isValidCodePoint(cp))
      return -1;
    int lo = 0, hi = blocks.size() - 1;
    while (lo <= hi)
    {
      int mid = (lo + hi) >>> 1;
      Block block = blocks.get(mid);
      if (cp < block.start)
        hi = mid - 1;
      else if (cp > block.end)
        lo = mid + 1;
      else
        return mid;
    }
    return -1;
  }

  String category(int cp)
  {
    return Character.isValidCodePoint(cp) ? CATEGORY_NAMES[categoryCode(cp)] : "Invalid Code Point";
  }

  String label(int cp)
  {
    if (!Character.isValidCodePoint(cp))
      return notation(cp);
    if (cp <= 0x1F)
      return text(0x2400 + cp); // C0 control pictures.
    if (cp == 0x7F)
      return "\u2421";

    int prop = properties[floorIndex(propertyStarts, cp)] & 0xFF;
    if ((prop & HIDDEN) == 0)
      return glyph(cp, prop);
    return (prop & (HIDDEN - 1)) == Character.SPACE_SEPARATOR ? "\u2423" : notation(cp);
  }

  String preview(Block block)
  {
    StringBuilder result = new StringBuilder();
    int cp = block.start, count = 0;
    for (int i = floorIndex(propertyStarts, cp); cp <= block.end; i++)
    {
      int prop = properties[i] & 0xFF;
      int next = i + 1 < propertyStarts.length ? propertyStarts[i + 1] : LIMIT;
      // Skip entire invisible runs, including the supplementary private-use areas.
      if ((prop & HIDDEN) == 0)
        for (int end = Math.min(next - 1, block.end); cp <= end; cp++)
        {
          if (count != 0)
            result.append(' ');
          result.append(glyph(cp, prop));
          if (++count == 3)
            return result.toString();
        }
      cp = next;
    }
    return result.toString();
  }

  private static String glyph(int cp, int category)
  {
    return category >= Character.NON_SPACING_MARK && category <= Character.COMBINING_SPACING_MARK
        ? "\u25CC" + text(cp) : text(cp);
  }

  int uppercase(int cp)
  {
    int i = Arrays.binarySearch(uppercaseFrom, cp);
    return i < 0 ? cp : uppercaseTo[i];
  }

  private static String hex(int cp)
  {
    String digits = Integer.toHexString(cp).toUpperCase(Locale.ROOT);
    return digits.length() < 4 ? "0000".substring(digits.length()) + digits : digits;
  }

  static String notation(int cp)
  {
    return Character.isValidCodePoint(cp) ? "U+" + hex(cp) : "Invalid Code Point";
  }

  static String text(int cp)
  {
    if (!Character.isValidCodePoint(cp) || (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE))
      return null;
    return new String(Character.toChars(cp));
  }
}
