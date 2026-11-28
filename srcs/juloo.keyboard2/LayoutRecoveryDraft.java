package juloo.keyboard2;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Temporary source snapshots, addressed by filename in activity saved state. */
final class LayoutRecoveryDraft
{
  static String save(File cache, String source) throws IOException
  {
    File file = File.createTempFile("layout-recovery-", ".xml", cache);
    try (FileOutputStream out = new FileOutputStream(file))
    {
      out.write(source.getBytes(StandardCharsets.UTF_8));
    }
    catch (IOException e)
    {
      file.delete();
      throw e;
    }
    return file.getName();
  }

  static String load(File cache, String token) throws IOException
  {
    File file = snapshot(cache, token);
    if (file == null)
      throw new IOException("Invalid layout recovery token");
    try (FileInputStream in = new FileInputStream(file))
    {
      return new String(Utils.read_all_bytes(in), StandardCharsets.UTF_8);
    }
  }

  static void discard(File cache, String token)
  {
    File file = snapshot(cache, token);
    if (file != null)
      file.delete();
  }

  private static File snapshot(File cache, String token)
  {
    return token != null && token.matches("layout-recovery-[0-9-]+\\.xml")
        ? new File(cache, token) : null;
  }
}
