package com.ccomp.br.domain.events.certificate.web;

import com.ccomp.br.domain.events.certificate.application.boxes.ActivityCertificateBoxServices;
import com.ccomp.br.domain.events.certificate.application.boxes.CertificateBoxServices;
import com.ccomp.br.domain.events.certificate.application.CertificateCoverService;
import com.ccomp.br.domain.events.certificate.application.GeneratedCertificate;
import com.ccomp.br.domain.events.certificate.application.issuance.AutomaticCertificateServices;
import com.ccomp.br.domain.events.certificate.application.issuance.ManualCertificateServices;
import com.ccomp.br.domain.events.certificate.application.issuance.ManualParticipantCertificateServices;
import com.ccomp.br.domain.events.certificate.application.CertificateValidatorService;
import com.ccomp.br.domain.events.certificate.dto.BoxElementDTO;
import com.ccomp.br.domain.events.certificate.dto.CertificateValidationResponse;
import com.ccomp.br.domain.events.certificate.dto.ManualCertificateContentRequest;
import com.ccomp.br.domain.events.certificate.enums.EnumEventCertificateTemplateType;
import com.ccomp.br.domain.events.certificate.persistence.EventActivityBoxTemplate;
import com.ccomp.br.domain.events.certificate.persistence.EventBoxTemplate;
import com.ccomp.br.domain.storage.external.StorageExternal;
import com.ccomp.br.shared.exceptions.AccessDeniedException;
import com.ccomp.br.shared.exceptions.DomainException;
import com.ccomp.br.shared.exceptions.GlobalExceptionHandler;
import com.ccomp.br.shared.exceptions.ResourceNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDateTime;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class EventCertificateControllerTest {
    private static final UUID PARTICIPANT_ID = UUID.fromString("9fab7424-adc0-46b6-a552-6024f60a9bd8");
    private static final String PREVIEW_URL = "/api/events/50/certificate-preview";
    private static final String SAVE_BOX_URL = "/api/events/50/certificate-box-template";
    private static final String VALIDATE_URL = "/api/events/certificates/validate/ABC12345";
    private static final String ACTIVITY_CERTIFICATE_URL = "/api/events/activities/77/certificate";
    private static final String BOX_TEMPLATE_URL = "/api/events/50/certificate-box-template";
    private static final String ACTIVITY_BOX_TEMPLATE_URL = "/api/events/50/activity-certificate-box-template";
    private static final String COVER_TEMPLATE_URL = "/api/events/50/certificate-cover-template";
    private static final String EVENT_CERTIFICATE_URL = "/api/events/50/certificate";
    private static final String CUSTOM_MANUAL_PREVIEW_URL = "/api/events/50/certificate/manual/preview";
    private static final String CUSTOM_MANUAL_CERTIFICATE_URL = "/api/events/50/certificate/manual";
    private static final String ACTIVITY_PREVIEW_URL = "/api/events/50/activity-certificate-preview";
    private static final String ACTIVITY_SAVE_BOX_URL = "/api/events/50/activity-certificate-box-template";
    private static final String CUSTOM_MANUAL_BODY = """
            {
              "boxes": [
                {"textTemplate": "Certificado para {nome}", "x": 0.1, "y": 0.2, "width": 0.8}
              ],
              "variables": {"{nome}": "Ana Souza"}
            }
            """;
    private static final String SAVE_BOX_BODY = """
            {
              "boxes": [
                {"textTemplate": "{participante.nome}", "x": 0.1, "y": 0.1, "width": 0.5}
              ]
            }
            """;

    @Mock
    private CertificateCoverService certificateCoverService;

    @Mock
    private CertificateBoxServices certificateBoxServices;

    @Mock
    private AutomaticCertificateServices automaticCertificateServices;

    @Mock
    private ManualCertificateServices manualCertificateServices;

    @Mock
    private ManualParticipantCertificateServices manualParticipantCertificateServices;

    @Mock
    private ActivityCertificateBoxServices activityCertificateBoxServices;

    @Mock
    private CertificateValidatorService certificateValidatorService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .claim("sub", "9fab7424-adc0-46b6-a552-6024f60a9bd8")
                .build();
        Authentication authentication =
                new UsernamePasswordAuthenticationToken(jwt, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(authentication);

        var managementController = new EventCertificateManagementController(certificateCoverService,
                certificateBoxServices,
                activityCertificateBoxServices);
        var issuanceController = new EventCertificateIssuanceController(automaticCertificateServices);
        var manualController = new EventCertificateManualController(manualCertificateServices,
                manualParticipantCertificateServices);
        var validationController = new EventCertificateValidationController(certificateValidatorService);
        mockMvc = MockMvcBuilders.standaloneSetup(
                        managementController, issuanceController, manualController, validationController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void generatePreview_eventNotFound_returns404Json() throws Exception {
        when(certificateCoverService.loadCoverTemplate(eq(50L), any()))
                .thenThrow(new ResourceNotFoundException("Evento não encontrado."));

        mockMvc.perform(get(PREVIEW_URL)
                        .accept(MediaType.IMAGE_PNG, MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]").value("Evento não encontrado."));
    }

    @Test
    void generatePreview_accessDenied_returns403Json() throws Exception {
        when(certificateCoverService.loadCoverTemplate(eq(50L), any()))
                .thenThrow(new AccessDeniedException("O usuário não tem acesso a este recurso."));

        mockMvc.perform(get(PREVIEW_URL)
                        .accept(MediaType.IMAGE_PNG, MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]").value("O usuário não tem acesso a este recurso."));
    }

    @Test
    void generatePreview_validTemplate_returnsInlinePng() throws Exception {
        when(certificateCoverService.loadCoverTemplate(eq(50L), any())).thenReturn(testCover());
        when(certificateBoxServices.loadBoxTemplate(eq(50L), any())).thenReturn(eventTemplate());

        mockMvc.perform(get(PREVIEW_URL).accept(MediaType.IMAGE_PNG))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"certificado-previa.png\""));
    }

    @Test
    void generateInstructorAndEditorPreviews_returnsInlinePng() throws Exception {
        when(certificateCoverService.loadCoverTemplate(eq(50L), any())).thenReturn(testCover());
        when(certificateBoxServices.loadBoxTemplate(eq(50L), any(), any()))
                .thenReturn(eventTemplate());

        for (String type : List.of("INSTRUCTOR", "EDITOR")) {
            mockMvc.perform(get(PREVIEW_URL).param("type", type).accept(MediaType.IMAGE_PNG))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG));
        }
    }

    @Test
    void generateActivityPreview_validTemplate_returnsInlinePng() throws Exception {
        when(certificateCoverService.loadCoverTemplate(eq(50L), any())).thenReturn(testCover());
        when(activityCertificateBoxServices.loadBoxTemplate(eq(50L), any())).thenReturn(activityTemplate());

        mockMvc.perform(get(ACTIVITY_PREVIEW_URL).accept(MediaType.IMAGE_PNG))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"certificado-previa.png\""));
    }

    @Test
    void saveBoxTemplate_accessDenied_returns403Json() throws Exception {
        doThrow(new AccessDeniedException("O usuário não tem acesso a este recurso."))
                .when(certificateBoxServices).saveBoxTemplate(eq(50L), any(), any());

        mockMvc.perform(post(SAVE_BOX_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SAVE_BOX_BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]").value("O usuário não tem acesso a este recurso."));
    }

    @Test
    void saveBoxTemplate_domainError_returns400Json() throws Exception {
        doThrow(new DomainException("A lista de caixas não pode estar vazia."))
                .when(certificateBoxServices).saveBoxTemplate(eq(50L), any(), any());

        mockMvc.perform(post(SAVE_BOX_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SAVE_BOX_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]").value("A lista de caixas não pode estar vazia."));
    }

    @Test
    void saveBoxTemplate_validRequest_returnsSuccess() throws Exception {
        mockMvc.perform(post(SAVE_BOX_URL).contentType(MediaType.APPLICATION_JSON).content(SAVE_BOX_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("Template de caixas salvo com sucesso."));
        verify(certificateBoxServices).saveBoxTemplate(eq(50L), eq(PARTICIPANT_ID), any());
    }

    @Test
    void saveActivityBoxTemplate_validRequest_returnsSuccess() throws Exception {
        mockMvc.perform(post(ACTIVITY_SAVE_BOX_URL).contentType(MediaType.APPLICATION_JSON).content(SAVE_BOX_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("Template de caixas do certificado de atividade salvo com sucesso."));
        verify(activityCertificateBoxServices).saveBoxTemplate(eq(50L), eq(PARTICIPANT_ID), any());
    }

    @Test
    void loadCertificateVariables_returnsSupportedVariables() throws Exception {
        mockMvc.perform(get("/api/events/certificate-variables"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("{participante.nome}"))
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void loadActivityCertificateVariables_includesEventDates() throws Exception {
        mockMvc.perform(get("/api/events/certificate-variables").param("type", "ACTIVITY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasItem("{evento.data_inicio}")))
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasItem("{evento.data_fim}")));
    }

    @Test
    void loadInstructorCertificateVariables_returnsRoleSpecificVariables() throws Exception {
        mockMvc.perform(get("/api/events/certificate-variables").param("type", "INSTRUCTOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("{ministrante.nome}"))
                .andExpect(jsonPath("$[1]").value("{ministrante.carga_horaria}"))
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.hasItem("{atividade.nome}"))));
        mockMvc.perform(get("/api/events/certificate-variables").param("type", "INSTRUCTOR"))
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasItem("{participante.nome}")))
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasItem("{evento.carga_horaria}")))
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasItem("{evento.data_inicio}")))
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasItem("{evento.data_fim}")));
    }

    @Test
    void loadEditorCertificateVariables_returnsEverySupportedVariable() throws Exception {
        mockMvc.perform(get("/api/events/certificate-variables").param("type", "EDITOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasItem("{equipe.nome}")))
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasItem("{participante.nome}")))
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasItem("{evento.carga_horaria}")))
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasItem("{evento.data_inicio}")))
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasItem("{evento.data_fim}")))
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.hasItem("{atividade.nome}"))));
    }

    @Test
    void validateCertificate_validCode_returnsCertificateData() throws Exception {
        when(certificateValidatorService.validate("ABC12345"))
                .thenReturn(new CertificateValidationResponse(
                        "ABC12345",
                        PARTICIPANT_ID,
                        "Ana Souza",
                        "Semanas de Tecnologia",
                        null,
                        null,
                        LocalDateTime.of(2026, 10, 12, 10, 0)));

        mockMvc.perform(get(VALIDATE_URL))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("ABC12345"))
                .andExpect(jsonPath("$.participantName").value("Ana Souza"))
                .andExpect(jsonPath("$.eventTitle").value("Semanas de Tecnologia"))
                .andExpect(jsonPath("$.activityTitle").doesNotExist())
                .andExpect(jsonPath("$.workloadHours").doesNotExist())
                .andExpect(jsonPath("$.issuedAt").value("2026-10-12T10:00:00"));
    }

    @Test
    void validateCertificate_unknownCode_returns404Json() throws Exception {
        when(certificateValidatorService.validate(anyString()))
                .thenThrow(new ResourceNotFoundException("Certificado não encontrado para o código informado."));

        mockMvc.perform(get(VALIDATE_URL))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]")
                        .value("Certificado não encontrado para o código informado."));
    }

    @Test
    void buildCertificateFromActivity_validRequest_returnsPngWithDisposition() throws Exception {
        when(automaticCertificateServices.buildCertificateFromActivity(eq(77L), any(), eq("Ana Atividade")))
                .thenReturn(generatedCertificate("certificado-atividade-ana-atividade.png"));

        mockMvc.perform(get(ACTIVITY_CERTIFICATE_URL).param("name", "Ana Atividade"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"certificado-atividade-ana-atividade.png\""));
        verify(automaticCertificateServices).buildCertificateFromActivity(eq(77L), any(), eq("Ana Atividade"));
    }

    @Test
    void buildCertificateFromEvent_validRequest_returnsPngWithDisposition() throws Exception {
        when(automaticCertificateServices.buildCertificateFromEvent(eq(50L), any(), isNull()))
                .thenReturn(generatedCertificate("certificado-evento-ana-souza.png"));

        mockMvc.perform(get(EVENT_CERTIFICATE_URL))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"certificado-evento-ana-souza.png\""));
    }

    @Test
    void buildCertificateFromEvent_forwardsOptionalParticipantName() throws Exception {
        when(automaticCertificateServices.buildCertificateFromEvent(eq(50L), any(), eq("Ana Souza")))
                .thenReturn(generatedCertificate("certificado-evento-ana-souza.png"));

        mockMvc.perform(get(EVENT_CERTIFICATE_URL).param("name", "Ana Souza"))
                .andExpect(status().isOk());

        verify(automaticCertificateServices).buildCertificateFromEvent(eq(50L), any(), eq("Ana Souza"));
    }

    @Test
    void previewCustomManualCertificate_returnsInlinePngAndUsesFrontendContent() throws Exception {
        when(manualCertificateServices.previewCustomCertificate(eq(50L), any(), any()))
                .thenReturn(generatedCertificate("certificado-evento-ana-souza.png"));

        mockMvc.perform(post(CUSTOM_MANUAL_PREVIEW_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CUSTOM_MANUAL_BODY))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"certificado-evento-ana-souza.png\""));

        verify(manualCertificateServices).previewCustomCertificate(
                eq(50L), eq(PARTICIPANT_ID), any(ManualCertificateContentRequest.class));
    }

    @Test
    void issueCustomManualCertificate_returnsPngAttachmentAndUsesFrontendContent() throws Exception {
        when(manualCertificateServices.issueCustomCertificate(eq(50L), any(), any()))
                .thenReturn(generatedCertificate("certificado-evento-ana-souza.png"));

        mockMvc.perform(post(CUSTOM_MANUAL_CERTIFICATE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CUSTOM_MANUAL_BODY))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"certificado-evento-ana-souza.png\""));

        verify(manualCertificateServices).issueCustomCertificate(
                eq(50L), eq(PARTICIPANT_ID), any(ManualCertificateContentRequest.class));
    }

    @Test
    void issueManualParticipantEventCertificate_returnsPngAttachment() throws Exception {
        when(manualParticipantCertificateServices.buildEventCertificate(50L, 80L, PARTICIPANT_ID))
                .thenReturn(generatedCertificate("certificado-evento-ana-souza.png"));

        mockMvc.perform(post("/api/events/50/enrollments/80/certificate/manual"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"certificado-evento-ana-souza.png\""));
        verify(manualParticipantCertificateServices).buildEventCertificate(50L, 80L, PARTICIPANT_ID);
    }

    @Test
    void issueManualParticipantActivityCertificate_returnsPngAttachment() throws Exception {
        when(manualParticipantCertificateServices.buildActivityCertificate(50L, 77L, 80L, PARTICIPANT_ID))
                .thenReturn(generatedCertificate("certificado-atividade-ana-souza.png"));

        mockMvc.perform(post("/api/events/50/activities/77/enrollments/80/certificate/manual"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"certificado-atividade-ana-souza.png\""));
        verify(manualParticipantCertificateServices)
                .buildActivityCertificate(50L, 77L, 80L, PARTICIPANT_ID);
    }

    @Test
    void emailManualParticipantEventCertificate_returnsSuccess() throws Exception {
        mockMvc.perform(post("/api/events/50/enrollments/80/certificate/manual/email"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("Certificado enviado por e-mail."));
        verify(manualParticipantCertificateServices).sendEventCertificateByEmail(50L, 80L, PARTICIPANT_ID);
    }

    @Test
    void emailAllManualParticipantEventCertificates_returnsServiceSummary() throws Exception {
        when(manualParticipantCertificateServices.sendEventCertificatesByEmail(50L, PARTICIPANT_ID))
                .thenReturn("Certificados enviados: 4.");

        mockMvc.perform(post("/api/events/50/certificates/manual/email/all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("Certificados enviados: 4."));
        verify(manualParticipantCertificateServices).sendEventCertificatesByEmail(50L, PARTICIPANT_ID);
    }

    @Test
    void emailManualParticipantActivityCertificate_returnsSuccess() throws Exception {
        mockMvc.perform(post("/api/events/50/activities/77/enrollments/80/certificate/manual/email"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("Certificado enviado por e-mail."));
        verify(manualParticipantCertificateServices)
                .sendActivityCertificateByEmail(50L, 77L, 80L, PARTICIPANT_ID);
    }

    @Test
    void emailAllManualParticipantActivityCertificates_returnsServiceSummary() throws Exception {
        when(manualParticipantCertificateServices.sendActivityCertificatesByEmail(50L, 77L, PARTICIPANT_ID))
                .thenReturn("Certificados enviados: 3.");

        mockMvc.perform(post("/api/events/50/activities/77/certificates/manual/email/all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("Certificados enviados: 3."));
        verify(manualParticipantCertificateServices)
                .sendActivityCertificatesByEmail(50L, 77L, PARTICIPANT_ID);
    }

    @Test
    void uploadCoverTemplate_validFile_returnsSuccess() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "cover.png", "image/png", new byte[]{1, 2, 3});

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart(COVER_TEMPLATE_URL).file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("Fundo do certificado atualizado com sucesso."));
        verify(certificateCoverService).uploadCoverTemplate(eq(50L), eq(PARTICIPANT_ID), any());
    }

    @Test
    void buildCertificateFromActivity_notSubscribed_returns404Json() throws Exception {
        when(automaticCertificateServices.buildCertificateFromActivity(eq(77L), any(), isNull()))
                .thenThrow(new ResourceNotFoundException("O usuário não é inscrito nesta atividade."));

        mockMvc.perform(get(ACTIVITY_CERTIFICATE_URL))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]").value("O usuário não é inscrito nesta atividade."));
    }

    @Test
    void buildCertificateFromActivity_checkInNotDone_returns400Json() throws Exception {
        when(automaticCertificateServices.buildCertificateFromActivity(eq(77L), any(), isNull()))
                .thenThrow(new DomainException("O inscrito não participou desta atividade."));

        mockMvc.perform(get(ACTIVITY_CERTIFICATE_URL))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]").value("O inscrito não participou desta atividade."));
    }

    @Test
    void getBoxTemplate_returnsTemplateInUse() throws Exception {
        when(certificateBoxServices.loadBoxTemplate(eq(50L), any()))
                .thenReturn(EventBoxTemplate.builder()
                        .eventId(50L)
                        .boxes(List.of(new BoxElementDTO(
                                "Certificamos que {participante.nome}", 0.1, 0.1, 0.5, 25f, null, null)))
                        .variables(List.of("{participante.nome}"))
                        .build());

        mockMvc.perform(get(BOX_TEMPLATE_URL))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.boxes[0].textTemplate")
                        .value("Certificamos que {participante.nome}"))
                .andExpect(jsonPath("$.variables[0]").value("{participante.nome}"));
    }

    @Test
    void getInstructorBoxTemplate_returnsInstructorBoxesAndVariables() throws Exception {
        when(certificateBoxServices.loadBoxTemplate(eq(50L), any(), eq(EnumEventCertificateTemplateType.INSTRUCTOR)))
                .thenReturn(EventBoxTemplate.builder().eventId(50L)
                        .boxes(List.of(new BoxElementDTO("Ministrante {ministrante.nome}", 0.1, 0.2, 0.7, 25f, null, null)))
                        .variables(List.of("{ministrante.nome}")).build());

        mockMvc.perform(get(BOX_TEMPLATE_URL).param("type", "INSTRUCTOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.boxes[0].textTemplate").value("Ministrante {ministrante.nome}"))
                .andExpect(jsonPath("$.variables[0]").value("{ministrante.nome}"));
        verify(certificateBoxServices).loadBoxTemplate(eq(50L), any(), eq(EnumEventCertificateTemplateType.INSTRUCTOR));
    }

    @Test
    void getEditorBoxTemplate_returnsEditorBoxesAndVariables() throws Exception {
        when(certificateBoxServices.loadBoxTemplate(eq(50L), any(), eq(EnumEventCertificateTemplateType.EDITOR)))
                .thenReturn(EventBoxTemplate.builder().eventId(50L)
                        .boxes(List.of(new BoxElementDTO("Equipe {equipe.nome}", 0.1, 0.2, 0.7, 25f, null, null)))
                        .variables(List.of("{equipe.nome}")).build());

        mockMvc.perform(get(BOX_TEMPLATE_URL).param("type", "EDITOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.boxes[0].textTemplate").value("Equipe {equipe.nome}"))
                .andExpect(jsonPath("$.variables[0]").value("{equipe.nome}"));
        verify(certificateBoxServices).loadBoxTemplate(eq(50L), any(), eq(EnumEventCertificateTemplateType.EDITOR));
    }

    @Test
    void getBoxTemplate_accessDenied_returns403Json() throws Exception {
        when(certificateBoxServices.loadBoxTemplate(eq(50L), any()))
                .thenThrow(new AccessDeniedException("O usuário não tem acesso a este recurso."));

        mockMvc.perform(get(BOX_TEMPLATE_URL))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]").value("O usuário não tem acesso a este recurso."));
    }

    @Test
    void getActivityBoxTemplate_returnsTemplateInUse() throws Exception {
        when(activityCertificateBoxServices.loadBoxTemplate(eq(50L), any()))
                .thenReturn(EventActivityBoxTemplate.builder()
                        .eventId(50L)
                        .boxes(List.of(new BoxElementDTO(
                                "Atividade de {participante.nome}", 0.1, 0.1, 0.5, 25f, null, null)))
                        .variables(List.of("{participante.nome}"))
                        .build());

        mockMvc.perform(get(ACTIVITY_BOX_TEMPLATE_URL))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.boxes[0].textTemplate").value("Atividade de {participante.nome}"))
                .andExpect(jsonPath("$.variables[0]").value("{participante.nome}"));
    }

    @Test
    void getActivityBoxTemplate_accessDenied_returns403Json() throws Exception {
        when(activityCertificateBoxServices.loadBoxTemplate(eq(50L), any()))
                .thenThrow(new AccessDeniedException("O usuário não tem acesso a este recurso."));

        mockMvc.perform(get(ACTIVITY_BOX_TEMPLATE_URL))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]").value("O usuário não tem acesso a este recurso."));
    }

    @Test
    void getCoverTemplate_returnsImageInUse() throws Exception {
        when(certificateCoverService.loadCoverTemplate(eq(50L), any()))
                .thenReturn(new StorageExternal.StoredFile(
                        new org.springframework.core.io.ByteArrayResource(new byte[]{1, 2, 3}),
                        MediaType.IMAGE_PNG_VALUE));

        mockMvc.perform(get(COVER_TEMPLATE_URL))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG));
    }

    @Test
    void getCoverTemplate_accessDenied_returns403Json() throws Exception {
        when(certificateCoverService.loadCoverTemplate(eq(50L), any()))
                .thenThrow(new AccessDeniedException("O usuário não tem acesso a este recurso."));

        mockMvc.perform(get(COVER_TEMPLATE_URL)
                        .accept(MediaType.IMAGE_PNG, MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]").value("O usuário não tem acesso a este recurso."));
    }

    @Test
    void getCoverTemplate_eventNotFound_returns404Json() throws Exception {
        when(certificateCoverService.loadCoverTemplate(eq(50L), any()))
                .thenThrow(new ResourceNotFoundException("Evento não encontrado."));

        mockMvc.perform(get(COVER_TEMPLATE_URL)
                        .accept(MediaType.IMAGE_PNG, MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]").value("Evento não encontrado."));
    }

    @Test
    void deleteCoverTemplate_removed_returnsNoContent() throws Exception {
        when(certificateCoverService.deleteCoverTemplate(eq(50L), any())).thenReturn(true);

        mockMvc.perform(delete(COVER_TEMPLATE_URL))
                .andExpect(status().isNoContent());
    }

    @Test
    void deleteCoverTemplate_withoutSavedCover_returns404Json() throws Exception {
        when(certificateCoverService.deleteCoverTemplate(eq(50L), any())).thenReturn(false);

        mockMvc.perform(delete(COVER_TEMPLATE_URL))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.response")
                        .value("Este evento não possui um fundo de certificado definido."));
    }

    @Test
    void deleteCoverTemplate_accessDenied_returns403Json() throws Exception {
        doThrow(new AccessDeniedException("O usuário não tem acesso a este recurso."))
                .when(certificateCoverService).deleteCoverTemplate(eq(50L), any());

        mockMvc.perform(delete(COVER_TEMPLATE_URL))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.messages[0]").value("O usuário não tem acesso a este recurso."));
    }

    private EventBoxTemplate eventTemplate() {
        return EventBoxTemplate.builder()
                .eventId(50L)
                .boxes(List.of(new BoxElementDTO("Evento {evento.title}", 0.1, 0.1, 0.8, 24f, "#000000", null)))
                .variables(List.of("{evento.title}"))
                .build();
    }

    private EventActivityBoxTemplate activityTemplate() {
        return EventActivityBoxTemplate.builder()
                .eventId(50L)
                .boxes(List.of(new BoxElementDTO("Atividade {atividade.nome}", 0.1, 0.1, 0.8, 24f, "#000000", null)))
                .variables(List.of("{atividade.nome}"))
                .build();
    }

    private GeneratedCertificate generatedCertificate(String fileName) {
        return new GeneratedCertificate(new StorageExternal.StoredFile(
                new org.springframework.core.io.ByteArrayResource(new byte[]{1, 2, 3}),
                MediaType.IMAGE_PNG_VALUE), fileName);
    }

    private StorageExternal.StoredFile testCover() throws Exception {
        BufferedImage image = new BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        graphics.dispose();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return new StorageExternal.StoredFile(
                new org.springframework.core.io.ByteArrayResource(output.toByteArray()), MediaType.IMAGE_PNG_VALUE);
    }
}
