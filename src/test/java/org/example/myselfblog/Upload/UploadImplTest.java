package org.example.myselfblog.Upload;

import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UploadImplTest {

    @Mock
    private UserMapper userMapper;
    @InjectMocks
    private UploadImpl service;
    @TempDir
    Path directory;

    @BeforeEach
    void useTemporaryUploadDirectory() {
        // 所有文件都写入 JUnit 自动清理的临时目录。
        ReflectionTestUtils.setField(service, "uploadDir", directory.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"png", "jpeg"})
    void detectsActualFormatAndGeneratesSafeFilename(String format) throws Exception {
        loginAs("1");
        byte[] bytes = image(format, 2, 2);
        MultipartFile file = new MockMultipartFile("file", "../../fake.exe", "text/plain", bytes);

        String url = service.uploadImage(file, 1L);

        String extension = format.equals("jpeg") ? "jpg" : "png";
        assertThat(url).matches("/images/[a-f0-9-]{36}\\." + extension);
        Path saved = directory.resolve(url.substring("/images/".length()));
        assertThat(saved.getParent()).isEqualTo(directory);
        assertThat(Files.readAllBytes(saved)).isEqualTo(bytes);
    }

    @Test
    void requiresLoginBeforeAccessingUserOrFile() {
        assertBusinessStatus(() -> service.uploadImage(null, null), 401);
        verifyNoInteractions(userMapper);
    }

    @Test
    void rejectsExpiredSession() {
        assertBusinessStatus(() -> service.uploadImage(null, 1L), 401);
    }

    @Test
    void ordinaryUserCannotUpload() {
        loginAs("0");
        assertBusinessStatus(() -> service.uploadImage(null, 1L), 403);
    }

    @Test
    void rejectsMissingAndEmptyFile() {
        loginAs("1");
        assertBusinessStatus(() -> service.uploadImage(null, 1L), 400);
        assertBusinessStatus(() -> service.uploadImage(new MockMultipartFile("file", new byte[0]), 1L), 400);
    }

    @Test
    void rejectsFilesOverFiveMegabytesBeforeDecoding() throws Exception {
        loginAs("1");
        MultipartFile file = mock(MultipartFile.class);
        when(file.getSize()).thenReturn(5L * 1024 * 1024 + 1);

        assertBusinessStatus(() -> service.uploadImage(file, 1L), 413);
        verify(file, never()).getInputStream();
    }

    @Test
    void rejectsTextDisguisedAsPng() {
        loginAs("1");
        MultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", "not an image".getBytes());
        assertBusinessStatus(() -> service.uploadImage(file, 1L), 400);
    }

    @Test
    void rejectsUnsupportedImageFormat() throws Exception {
        loginAs("1");
        MultipartFile file = new MockMultipartFile("file", image("gif", 2, 2));
        assertBusinessStatus(() -> service.uploadImage(file, 1L), 400);
    }

    @Test
    void rejectsImageWiderThanFiveThousandPixels() throws Exception {
        loginAs("1");
        MultipartFile file = new MockMultipartFile("file", image("png", 5001, 1));
        assertBusinessStatus(() -> service.uploadImage(file, 1L), 400);
    }

    @Test
    void rejectsTruncatedImageContent() throws Exception {
        loginAs("1");
        MultipartFile file = new MockMultipartFile("file", Arrays.copyOf(image("png", 2, 2), 33));
        assertBusinessStatus(() -> service.uploadImage(file, 1L), 400);
    }

    @Test
    void convertsStorageFailureToBusinessError() throws Exception {
        loginAs("1");
        Path existingFile = directory.resolve("not-a-directory");
        Files.writeString(existingFile, "occupied");
        ReflectionTestUtils.setField(service, "uploadDir", existingFile.toString());
        MultipartFile file = new MockMultipartFile("file", image("png", 2, 2));

        assertBusinessStatus(() -> service.uploadImage(file, 1L), 500);
    }

    private void loginAs(String access) {
        User user = new User();
        user.setId(1L);
        user.setAccess(access);
        when(userMapper.selectById(1L)).thenReturn(user);
    }

    private static byte[] image(String format, int width, int height) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertThat(ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, output)).isTrue();
        return output.toByteArray();
    }

    private static void assertBusinessStatus(Runnable action, int status) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getStatus()).isEqualTo(status));
    }
}
