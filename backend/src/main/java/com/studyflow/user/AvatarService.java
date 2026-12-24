package com.studyflow.user;

import com.studyflow.common.ApiException;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AvatarService {
  private static final long MAX_BYTES = 5L * 1024 * 1024;
  private static final long MAX_PIXELS = 16_000_000;
  private static final int OUTPUT_SIZE = 512;
  private final Path root;
  private final UserRepository users;
  private final TransactionTemplate transaction;

  public AvatarService(@Value("${studyflow.avatar-directory}") String directory, UserRepository users,
                       PlatformTransactionManager transactions) {
    this.root = Path.of(directory).toAbsolutePath().normalize();
    this.users = users;
    this.transaction = new TransactionTemplate(transactions);
  }

  public UserProfileView upload(long id, MultipartFile file) {
    BufferedImage image = decode(file);
    String key = UUID.randomUUID().toString().replace("-", "") + ".png";
    Path path = path(id, key);
    try {
      Files.createDirectories(path.getParent());
      try (var output = Files.newOutputStream(path, java.nio.file.StandardOpenOption.CREATE_NEW,
          java.nio.file.StandardOpenOption.WRITE)) {
        if (!ImageIO.write(scale(image), "png", output)) throw new IOException("PNG writer unavailable");
      }
    } catch (IOException e) {
      removeFile(id, key);
      throw new ApiException(503, "AVATAR_STORAGE_UNAVAILABLE", "头像存储暂时不可用");
    }
    try { return replace(id, key); }
    catch (RuntimeException e) { removeFile(id, key); throw e; }
  }

  public UserProfileView reset(long id) { return replace(id, null); }

  public Resource read(long id, String key) {
    if (!validKey(key) || !users.hasAvatar(id, key)) throw ApiException.missing();
    return fileResource(id, key);
  }

  public Resource readPublic(String key) {
    if (!validKey(key)) throw ApiException.missing();
    long owner = users.ownerByAvatar(key).orElseThrow(ApiException::missing);
    return fileResource(owner, key);
  }

  private Resource fileResource(long id, String key) {
    Path file = path(id, key);
    if (!Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) throw ApiException.missing();
    return new FileSystemResource(file);
  }

  private UserProfileView replace(long id, String key) {
    AvatarChange result = transaction.execute(status -> {
      String previous = users.lock(id).avatarKey();
      users.setAvatar(id, key);
      return new AvatarChange(previous, UserProfileView.from(users.require(id)));
    });
    removeFile(id, result.previousKey());
    return result.profile();
  }

  private BufferedImage decode(MultipartFile file) {
    if (file.isEmpty() || file.getSize() > MAX_BYTES) throw ApiException.invalid("头像大小需在 1 字节至 5MB 之间");
    try (var raw = file.getInputStream(); var input = new MemoryCacheImageInputStream(raw)) {
      var readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext()) throw invalidImage();
      var reader = readers.next();
      try {
        String format = reader.getFormatName().toLowerCase(Locale.ROOT);
        if (!Set.of("jpeg", "jpg", "png", "webp").contains(format)) throw invalidImage();
        reader.setInput(input, true, true);
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        if (width < 1 || height < 1 || (long) width * height > MAX_PIXELS) {
          throw ApiException.invalid("图片尺寸过大，像素数不能超过 1600 万");
        }
        BufferedImage image = reader.read(0);
        if (image == null) throw invalidImage();
        return image;
      } finally { reader.dispose(); }
    } catch (IOException | IllegalArgumentException e) { throw invalidImage(); }
  }

  private BufferedImage scale(BufferedImage image) {
    double ratio = Math.min(1.0, (double) OUTPUT_SIZE / Math.max(image.getWidth(), image.getHeight()));
    int width = Math.max(1, (int) Math.round(image.getWidth() * ratio));
    int height = Math.max(1, (int) Math.round(image.getHeight() * ratio));
    BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
    var graphics = result.createGraphics();
    try {
      graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      graphics.drawImage(image, 0, 0, width, height, null);
    } finally { graphics.dispose(); }
    return result;
  }

  private boolean validKey(String key) { return key != null && key.matches("[a-f0-9]{32}\\.png"); }
  private Path path(long id, String key) { return root.resolve(Long.toString(id)).resolve(key); }

  private void removeFile(long id, String key) {
    if (!validKey(key)) return;
    try { Files.deleteIfExists(path(id, key)); }
    catch (IOException e) {
      org.slf4j.LoggerFactory.getLogger(AvatarService.class).warn("Unable to remove an obsolete avatar file");
    }
  }

  private ApiException invalidImage() { return ApiException.invalid("请上传可正常解码的 JPG、PNG 或 WebP 图片"); }
  private record AvatarChange(String previousKey, UserProfileView profile) {}
}
