package com.culturaalsur.service;

import com.culturaalsur.entity.Post;
import com.culturaalsur.repository.PostRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Gives every post without a slug (those created before V13) one derived from its title. */
@Component
@RequiredArgsConstructor
@Slf4j
public class PostSlugBackfill implements ApplicationRunner {

    private final PostRepository postRepository;
    private final PostService postService;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (Post post : postRepository.findBySlugIsNull()) {
            post.setSlug(postService.uniqueSlug(post.getTitle(), post.getId()));
            postRepository.saveAndFlush(post);
            log.info("Post {} now has slug '{}'", post.getId(), post.getSlug());
        }
    }
}
