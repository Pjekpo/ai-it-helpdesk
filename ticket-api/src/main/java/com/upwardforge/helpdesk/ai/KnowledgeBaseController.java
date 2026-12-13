package com.upwardforge.helpdesk.ai;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lets a client search the knowledge base directly, for example to show fixes while a ticket is typed. */
@RestController
@RequestMapping("/api/kb")
@Tag(name = "AI triage")
public class KnowledgeBaseController {

    private final TriageService triage;

    public KnowledgeBaseController(TriageService triage) {
        this.triage = triage;
    }

    @GetMapping("/search")
    @Operation(operationId = "searchKnowledgeBase", summary = "Find the knowledge base articles that best match a problem")
    public List<KbArticle> search(
            @RequestParam @NotBlank @Size(max = 500) String q,
            @RequestParam(defaultValue = "3") @Min(1) @Max(10) int limit) {
        return triage.searchKnowledgeBase(q, limit);
    }
}
