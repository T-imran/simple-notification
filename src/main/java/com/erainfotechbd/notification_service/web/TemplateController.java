package com.erainfotechbd.notification_service.web;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.erainfotechbd.notification_service.service.TemplateService;
import com.erainfotechbd.notification_service.web.dto.TemplateDtos.CreateTemplateRequest;
import com.erainfotechbd.notification_service.web.dto.TemplateDtos.TemplateResponse;
import com.erainfotechbd.notification_service.web.dto.TemplateDtos.UpdateTemplateRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/templates")
@Tag(name = "Templates")
public class TemplateController {

    private final TemplateService service;

    public TemplateController(TemplateService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "List all email templates")
    public List<TemplateResponse> list() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a template by id")
    public TemplateResponse get(@PathVariable int id) {
        return service.findById(id);
    }

    @PostMapping
    @Operation(summary = "Create a new email template")
    public ResponseEntity<TemplateResponse> create(@Valid @RequestBody CreateTemplateRequest req) {
        TemplateResponse created = service.create(req);
        return ResponseEntity.created(URI.create("/api/v1/templates/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an email template")
    public TemplateResponse update(@PathVariable int id, @Valid @RequestBody UpdateTemplateRequest req) {
        return service.update(id, req);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an email template")
    public ResponseEntity<Void> delete(@PathVariable int id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
