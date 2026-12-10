package com.grivetyglobals.invoiceiq.service.ticket;

import com.grivetyglobals.invoiceiq.dto.ticket.KBDto;
import com.grivetyglobals.invoiceiq.entity.Company;
import com.grivetyglobals.invoiceiq.entity.ticket.KnowledgeBaseArticle;
import com.grivetyglobals.invoiceiq.exception.ResourceNotFoundException;
import com.grivetyglobals.invoiceiq.repository.CompanyRepository;
import com.grivetyglobals.invoiceiq.repository.ticket.KBRepository;
import com.grivetyglobals.invoiceiq.security.TenantAccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class KBService {

    private final KBRepository kbRepository;
    private final CompanyRepository companyRepository;
    private final KBMapper kbMapper;
    private final TenantAccessGuard tenantAccessGuard;

    @Transactional(readOnly = true)
    public List<KBDto> getArticlesByCompany(UUID companyId) {
        tenantAccessGuard.assertCompanyAccess(companyId, "KnowledgeBaseArticle", companyId);
        return kbRepository.findByCompanyIdOrderByCreatedAtDesc(companyId)
                .stream()
                .map(kbMapper::toDto)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public KBDto getArticle(UUID id) {
        KnowledgeBaseArticle article = kbRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Article not found"));
        tenantAccessGuard.assertCompanyAccess(article.getCompany().getId(), "KnowledgeBaseArticle", article.getId());
        return kbMapper.toDto(article);
    }

    public KBDto createArticle(UUID companyId, KBDto dto) {
        tenantAccessGuard.assertCompanyAccess(companyId, "KnowledgeBaseArticle", companyId);
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found"));

        KnowledgeBaseArticle article = kbMapper.toEntity(dto);
        article.setCompany(company);

        if (article.getArticleNo() == null || article.getArticleNo().isBlank()) {
            article.setArticleNo("KB-" + System.currentTimeMillis());
        }

        KnowledgeBaseArticle saved = kbRepository.save(article);
        return kbMapper.toDto(saved);
    }

    public KBDto updateArticle(UUID id, KBDto dto) {
        KnowledgeBaseArticle existing = kbRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Article not found"));
        tenantAccessGuard.assertCompanyAccess(existing.getCompany().getId(), "KnowledgeBaseArticle", existing.getId());

        kbMapper.updateEntityFromDto(dto, existing);
        KnowledgeBaseArticle updated = kbRepository.save(existing);
        return kbMapper.toDto(updated);
    }

    public void deleteArticle(UUID id) {
        KnowledgeBaseArticle existing = kbRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Article not found"));
        tenantAccessGuard.assertCompanyAccess(existing.getCompany().getId(), "KnowledgeBaseArticle", existing.getId());
        kbRepository.delete(existing);
    }
}
