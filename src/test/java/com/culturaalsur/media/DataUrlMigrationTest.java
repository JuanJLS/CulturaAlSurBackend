package com.culturaalsur.media;

import com.culturaalsur.entity.Post;
import com.culturaalsur.entity.PostMedia;
import com.culturaalsur.repository.CommentRepository;
import com.culturaalsur.repository.PostMediaRepository;
import com.culturaalsur.repository.PostRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class DataUrlMigrationTest {

    @Autowired private PostRepository postRepository;
    @Autowired private PostMediaRepository mediaRepository;
    @Autowired private CommentRepository commentRepository;
    @Autowired private ImageStorageService storage;
    @Autowired private TransactionTemplate tx;

    @BeforeEach
    void clean() {
        commentRepository.deleteAll();
        postRepository.deleteAll();
    }

    private static String dataUrl(int w, int h) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), "png", out);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    @Test
    void convertsCoverBodyAndMedia_leavesBrokenOnesAlone_andIsIdempotent() throws Exception {
        String broken = "data:image/png;base64,AAAA";
        Post post = Post.builder()
                .title("Old").category("x")
                .coverImageUrl(dataUrl(30, 20))
                .body("<p>a</p><figure><img src=\"" + dataUrl(50, 40) + "\" alt=\"\"></figure>"
                        + "<img src=\"" + broken + "\"><img src=\"https://example.com/x.jpg\">")
                .build();
        post.getMedia().add(PostMedia.builder().post(post).url(dataUrl(70, 60)).mediaType("IMAGE").build());
        Long id = postRepository.save(post).getId();

        DataUrlMigration migration = new DataUrlMigration(postRepository, mediaRepository, storage, tx);
        migration.run(null);
        migration.run(null); // second run changes nothing

        tx.executeWithoutResult(s -> {
            Post after = postRepository.findById(id).orElseThrow();
            assertThat(after.getCoverImageUrl()).matches("/media/[0-9a-f]{32}_30x20\\.jpg");
            assertThat(after.getBody())
                    .containsPattern("src=\"/media/[0-9a-f]{32}_50x40\\.jpg\"")
                    .contains("src=\"" + broken + "\"")
                    .contains("https://example.com/x.jpg")
                    .startsWith("<p>a</p>");
            assertThat(after.getMedia().getFirst().getUrl()).matches("/media/[0-9a-f]{32}_70x60\\.jpg");
        });
    }
}
