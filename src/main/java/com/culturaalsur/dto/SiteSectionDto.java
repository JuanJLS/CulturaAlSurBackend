package com.culturaalsur.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteSectionDto {
    private Long id;
    private String slug;
    private String nameEs;
    private String nameEn;
    private List<String> phrasesEs;
    private List<String> phrasesEn;
    private int position;
}
