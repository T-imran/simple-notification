package com.erainfotechbd.notification_service.service;

import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.erainfotechbd.notification_service.domain.AppException;
import com.erainfotechbd.notification_service.domain.EmailTemplate;
import com.erainfotechbd.notification_service.persistence.TemplateRepository;
import com.erainfotechbd.notification_service.web.dto.TemplateDtos.CreateTemplateRequest;
import com.erainfotechbd.notification_service.web.dto.TemplateDtos.TemplateResponse;
import com.erainfotechbd.notification_service.web.dto.TemplateDtos.UpdateTemplateRequest;

@Service
public class TemplateService {

    private final TemplateRepository repo;

    public TemplateService(TemplateRepository repo) {
        this.repo = repo;
    }

    public List<TemplateResponse> findAll() {
        return repo.findAll().stream().map(this::toResponse).toList();
    }

    public TemplateResponse findById(int id) {
        return repo.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> AppException.notFound("Template not found: " + id));
    }

    public TemplateResponse create(CreateTemplateRequest req) {
        try {
            EmailTemplate t = repo.insert(req.type(), req.name(), req.subject(), req.bodyHtml(),
                    req.variables() == null ? List.of() : req.variables());
            return toResponse(t);
        } catch (DuplicateKeyException e) {
            throw AppException.badRequest("Template type already exists: " + req.type().toUpperCase());
        }
    }

    public TemplateResponse update(int id, UpdateTemplateRequest req) {
        repo.findById(id).orElseThrow(() -> AppException.notFound("Template not found: " + id));
        try {
            EmailTemplate t = repo.update(id, req.type(), req.name(), req.subject(), req.bodyHtml(),
                    req.variables() == null ? List.of() : req.variables(), Boolean.TRUE.equals(req.active()));
            if (t == null) throw AppException.notFound("Template not found: " + id);
            return toResponse(t);
        } catch (DuplicateKeyException e) {
            throw AppException.badRequest("Template type already exists: " + req.type().toUpperCase());
        }
    }

    public void delete(int id) {
        repo.findById(id).orElseThrow(() -> AppException.notFound("Template not found: " + id));
        repo.delete(id);
    }

    public EmailTemplate requireActiveByType(String type) {
        return repo.findByType(type)
                .filter(EmailTemplate::active)
                .orElseThrow(() -> AppException.notFound("Active template not found for type: " + type.toUpperCase()));
    }

    private TemplateResponse toResponse(EmailTemplate t) {
        return new TemplateResponse(t.id(), t.type(), t.name(), t.subject(),
                t.bodyHtml(), t.variables(), t.active(), t.createdAt(), t.updatedAt());
    }
}
