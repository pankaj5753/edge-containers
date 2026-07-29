package com.snnsportmed.edgeapp.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.exception.InvalidMetadataException;
import com.snnsportmed.edgeapp.upload.FileUploadExtensionSupport;
import com.snnsportmed.edgeapp.upload.FileUploadFileTypeRegistry;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest(classes = {FileMetadataValidator.class, FileUploadFileTypeRegistry.class})
@EnableConfigurationProperties(EdgeProperties.class)
class FileMetadataValidatorTest {

    @Autowired
    private FileMetadataValidator validator;

    @Test
    void normalizeExtensions_splitCommaAndTrim_andIgnoreEmptySegments() {
        assertThat(FileMetadataValidator.normalizeExtensions(List.of("mp4", "mov,mpeg", " avi , "), "FILE_UPLOAD_VIDEO_EXTENSIONS"))
                .containsExactlyInAnyOrder("mp4", "mov", "mpeg", "avi");
        assertThat(FileMetadataValidator.normalizeExtensions(List.of("mp4,mov,mpeg,avi,"), "FILE_UPLOAD_VIDEO_EXTENSIONS"))
                .containsExactlyInAnyOrder("mp4", "mov", "mpeg", "avi");
    }

    @Test
    void validate_acceptsVideoMp4() {
        assertThatCode(() -> validator.validate("video", "arthroscopy-lateral-view.mp4")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsVideoMpeg() {
        assertThatCode(() -> validator.validate("video", "clip.mpeg")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsImageTiffUppercaseExtension() {
        assertThatCode(() -> validator.validate("image", "scan.TIFF")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsImageJpeg() {
        assertThatCode(() -> validator.validate("image", "x.jpeg")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsImageSvgAndBmp() {
        assertThatCode(() -> validator.validate("image", "icon.svg")).doesNotThrowAnyException();
        assertThatCode(() -> validator.validate("image", "bitmap.bmp")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsVideoMov() {
        assertThatCode(() -> validator.validate("video", "clip.mov")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsAudioMp3() {
        assertThatCode(() -> validator.validate("audio", "track.mp3")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsDocumentPdf() {
        assertThatCode(() -> validator.validate("document", "report.pdf")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsDocumentZip() {
        assertThatCode(() -> validator.validate("document", "bundle.zip")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsDocumentHtml() {
        assertThatCode(() -> validator.validate("document", "page.html")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsImageZip() {
        assertThatCode(() -> validator.validate("image", "bundle.zip")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsVideoZip() {
        assertThatCode(() -> validator.validate("video", "bundle.zip")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsAudioZip() {
        assertThatCode(() -> validator.validate("audio", "bundle.zip")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsLogZip() {
        assertThatCode(() -> validator.validate("log", "archive.zip")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsDicomZip() {
        assertThatCode(() -> validator.validate("dicom", "study.zip")).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsOtherZipOnly() {
        assertThatCode(() -> validator.validate("other", "misc.zip")).doesNotThrowAnyException();
        assertThatThrownBy(() -> validator.validate("other", "misc.pdf"))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("not valid for file_type other");
    }

    @Test
    void validate_rejectsDocumentNiiGzWhenGzNotAllowed() {
        assertThat(FileUploadExtensionSupport.extractExtension("brain.nii.gz")).isEqualTo("gz");
        assertThatThrownBy(() -> validator.validate("document", "brain.nii.gz"))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("not valid for file_type document");
    }

    @Test
    void validate_rejectsExtensionNotInDocumentSet() {
        assertThatThrownBy(() -> validator.validate("document", "x.exe"))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("not valid for file_type document");
    }

    @Test
    void validate_rejectsUnknownFileType() {
        assertThatThrownBy(() -> validator.validate("application", "x.exe"))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessage(
                        FileUploadConstants.messageAllowedFileTypes(
                                List.of("image", "video", "log", "dicom", "audio", "document", "other")));
    }

    @Test
    void validate_rejectsExeWithVideoType() {
        assertThatThrownBy(() -> validator.validate("video", "malware.exe"))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("not valid for file_type video");
    }

    @Test
    void validate_rejectsMissingExtension() {
        assertThatThrownBy(() -> validator.validate("video", "noextension"))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessage(FileUploadConstants.messageFileNameMissingExtension());
    }

    @Test
    void validate_acceptsLogTxtJsonAndLog() {
        assertThatCode(() -> validator.validate("log", "app.txt")).doesNotThrowAnyException();
        assertThatCode(() -> validator.validate("log", "data.json")).doesNotThrowAnyException();
        assertThatCode(() -> validator.validate("log", "trace.log")).doesNotThrowAnyException();
    }

    @Test
    void validate_rejectsLogExtensionWhenNotInAllowlist() {
        assertThatThrownBy(() -> validator.validate("log", "trace.csv"))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("not valid for file_type log");
    }

    @Test
    void extractExtension_emptyWhenNoDot() {
        assertThat(FileUploadExtensionSupport.extractExtension("nodot")).isEmpty();
    }

    @Test
    void validate_rejectsFileNameExceedingMaxLength() {
        String base = "a".repeat(97);
        assertThat(base + ".mp4").hasSize(101);
        assertThatThrownBy(() -> validator.validate("video", base + ".mp4"))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessage(FileUploadConstants.messageFileNameExceedsMaxLength());
    }

    @Test
    void validate_acceptsFileNameAtMaxLength() {
        String base = "a".repeat(96);
        assertThat(base + ".mp4").hasSize(FileUploadConstants.MAX_FILE_NAME_LENGTH);
        assertThatCode(() -> validator.validate("video", base + ".mp4")).doesNotThrowAnyException();
    }

    @Test
    void validateInitiatedBy_acceptsTabletAndCcuCaseInsensitive() {
        assertThatCode(() -> validator.validateInitiatedBy("tablet")).doesNotThrowAnyException();
        assertThatCode(() -> validator.validateInitiatedBy("TABLET")).doesNotThrowAnyException();
        assertThatCode(() -> validator.validateInitiatedBy("ccu")).doesNotThrowAnyException();
    }

    @Test
    void validateInitiatedBy_rejectsOtherValues() {
        assertThatThrownBy(() -> validator.validateInitiatedBy("mobile"))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessage(FileUploadConstants.messageInitiatedByMustBeTabletOrCcu());
    }

    @Test
    void validate_rejectsUnsafeFileNameWithPathSeparator() {
        assertThatThrownBy(() -> validator.validate("video", "foo/bar.mp4"))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessage(FileUploadConstants.messageUnsafeFileName());
    }

    @Test
    void validate_rejectsUnsafeFileNameTraversal() {
        assertThatThrownBy(() -> validator.validate("video", ".."))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessage(FileUploadConstants.messageUnsafeFileName());
    }

    @Nested
    @SpringBootTest(classes = {FileMetadataValidator.class, FileUploadFileTypeRegistry.class})
    @EnableConfigurationProperties(EdgeProperties.class)
    @TestPropertySource(
            properties = "edge.fileuploadproperties.video-extensions=mp4,mov,mpeg,avi,webm,zip")
    class VideoWebmExtensionTests {

        @Autowired
        private FileMetadataValidator webmValidator;

        @Test
        void validate_acceptsVideoWebm_whenExtensionConfigured() {
            assertThatCode(() -> webmValidator.validate("video", "clip.webm")).doesNotThrowAnyException();
        }
    }
}
