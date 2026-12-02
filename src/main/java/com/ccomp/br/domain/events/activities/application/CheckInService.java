package com.ccomp.br.domain.events.activities.application;

import com.ccomp.br.config.rabbit.RabbitMQConfig;
import com.ccomp.br.domain.events.activities.dto.CheckInDTO;
import com.ccomp.br.domain.events.activities.external.CheckInChannel;
import com.ccomp.br.domain.events.activities.external.CheckInMessageDTO;
import com.ccomp.br.domain.events.activities.persistence.EventActivity;
import com.ccomp.br.domain.events.activities.persistence.EventActivityRepository;
import com.ccomp.br.domain.events.activities.persistence.checkin.CheckIn;
import com.ccomp.br.domain.events.activities.persistence.checkin.CheckInCache;
import com.ccomp.br.domain.events.activities.persistence.checkin.CheckInRepository;
import com.ccomp.br.domain.events.activities.utils.CheckInMapper;
import com.ccomp.br.domain.events.core.application.EventAccessPolicy;
import com.ccomp.br.domain.events.core.dto.EventDTO;
import com.ccomp.br.domain.events.core.persistence.EventCache;
import com.ccomp.br.domain.events.enrollments.persistence.EnrollmentActivityDslRepository;
import com.ccomp.br.domain.events.enrollments.persistence.EnrollmentActivityRepository;
import com.ccomp.br.domain.events.enrollments.persistence.Enrollment;
import com.ccomp.br.domain.events.enrollments.persistence.EnrollmentRepository;
import com.ccomp.br.module.qrcode.QRCode;
import com.ccomp.br.shared.exceptions.AccessDeniedException;
import com.ccomp.br.shared.exceptions.DomainException;
import com.ccomp.br.shared.exceptions.ResourceNotFoundException;
import com.ccomp.br.shared.exceptions.ConflictException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

@Slf4j
@Service
public class CheckInService {
    private final CheckInRepository checkInRepository;
    private final CheckInCache checkInCache;
    private final CheckInMapper checkInMapper;
    private final EventActivityRepository activityRepository;
    private final EnrollmentActivityRepository enrollmentActivityRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final EnrollmentActivityDslRepository enrollmentActivityDslRepository;
    private final EventCache eventCache;
    private final EventAccessPolicy eventAccessPolicy;
    private final RabbitTemplate rabbitTemplate;
    private final Clock clock;

    @Value("${app.frontend.check-in-url}")
    private String checkInUrl;

    public CheckInService(CheckInRepository checkInRepository,
                          CheckInCache checkInCache, CheckInMapper checkInMapper,
                          EventActivityRepository activityRepository,
                          EnrollmentActivityRepository enrollmentActivityRepository,
                          EnrollmentRepository enrollmentRepository,
                          EnrollmentActivityDslRepository enrollmentActivityDslRepository, EventCache eventCache,
                          EventAccessPolicy eventAccessPolicy, RabbitTemplate rabbitTemplate, Clock clock) {
        this.checkInRepository = checkInRepository;
        this.checkInCache = checkInCache;
        this.checkInMapper = checkInMapper;
        this.activityRepository = activityRepository;
        this.enrollmentActivityRepository = enrollmentActivityRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.enrollmentActivityDslRepository = enrollmentActivityDslRepository;
        this.eventCache = eventCache;
        this.eventAccessPolicy = eventAccessPolicy;
        this.rabbitTemplate = rabbitTemplate;
        this.clock = clock;
    }

    public byte[] generateCode(long activityId, UUID userId) {
        EventActivity activity = activityRepository.findById(activityId)
                .orElseThrow(() -> new ResourceNotFoundException("Atividade não encontrada."));

        EventDTO event = eventCache.findById(activity.getEventId())
                .orElseThrow(() -> new ResourceNotFoundException("Evento não existe."));

        if(!eventAccessPolicy.canEdit(event, userId))
            throw new AccessDeniedException("O usuário não tem acesso a este recurso.");

        CheckInDTO checkIn = checkInCache.findByActivityId(activityId)
                .orElseGet(() -> {
                    CheckIn entity = checkInRepository.save(
                            CheckIn.builder()
                                    .activity(activity)
                                    .code(UUID.randomUUID())
                                    .build()
                    );

                    return checkInMapper.checkInToCheckInDTO(entity);
                });

        String url = String.format(checkInUrl + "?activity_id=%d&code=%s", checkIn.activityId(), checkIn.code());
        log.debug("URL: {}", url);

        try {
            BufferedImage image = QRCode.generateQRCodeImage(url, activity.getTitle());
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(image, "png", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Não foi possível gerar o QRCode.", e);
        }
    }

    @Transactional
    public void checkIn(long activityId, UUID userId, UUID presenceCode) {
        CheckInDTO checkIn = checkInCache.findByActivityId(activityId)
                .orElseThrow(() -> new ResourceNotFoundException("Código inválido."));

        if(!checkIn.checkCode(presenceCode))
            throw new DomainException("Código inválido");

        EventActivity activity = activityRepository.findById(activityId)
                .orElseThrow(() -> new ResourceNotFoundException("Atividade não existe."));

        if(!activity.isInProgress(LocalDateTime.now(clock)))
            throw new DomainException("Não é possível fazer check-in.");

        var enrollment = enrollmentActivityDslRepository.findByUserIdAndActivityId(userId, activityId)
                .orElseThrow(() -> new ResourceNotFoundException("O usuário não está inscrito na atividade."));

        if (enrollment.isCanceled())
            throw new ConflictException("A inscrição nesta atividade foi cancelada pela equipe.");
        if(enrollment.haveCheckIn())
            return;

        enrollment.makeAttendance(LocalDateTime.now(clock));
        enrollmentActivityRepository.save(enrollment);
        rabbitTemplate.convertAndSend(
                RabbitMQConfig.EXCHANGE_NAME,
                CheckInChannel.ROUTING,
                new CheckInMessageDTO(enrollment.getEnrollmentId(), activityId));
    }

    @Transactional
    public void markAttendanceManually(long activityId, Long enrollmentId, UUID managerId) {
        EventActivity activity = activityRepository.findById(activityId)
                .orElseThrow(() -> new ResourceNotFoundException("Atividade não encontrada."));
        EventDTO event = eventCache.findById(activity.getEventId())
                .orElseThrow(() -> new ResourceNotFoundException("Evento não existe."));
        if (!eventAccessPolicy.canEdit(event, managerId))
            throw new AccessDeniedException("O usuário não tem permissão para acessar este recurso.");

        var activityEnrollment = enrollmentActivityRepository.findByEnrollmentIdAndActivityId(enrollmentId, activityId)
                .orElseThrow(() -> new ResourceNotFoundException("A pessoa não está inscrita nesta atividade."));
        if (!activityEnrollment.getEnrollment().isActive())
            throw new ConflictException("A inscrição no evento não está ativa.");
        if (activityEnrollment.isCanceled())
            throw new ConflictException("A inscrição nesta atividade foi cancelada pela equipe.");
        if (activityEnrollment.haveCheckIn()) return;

        activityEnrollment.makeAttendance(LocalDateTime.now(clock));
        enrollmentActivityRepository.save(activityEnrollment);
        rabbitTemplate.convertAndSend(
                RabbitMQConfig.EXCHANGE_NAME,
                CheckInChannel.ROUTING,
                new CheckInMessageDTO(enrollmentId, activityId));
    }

    @Transactional
    public int markAllActiveAttendanceManually(long activityId, UUID managerId) {
        EventActivity activity = activityRepository.findById(activityId)
                .orElseThrow(() -> new ResourceNotFoundException("Atividade não encontrada."));
        EventDTO event = eventCache.findById(activity.getEventId())
                .orElseThrow(() -> new ResourceNotFoundException("Evento não existe."));
        if (!eventAccessPolicy.canEdit(event, managerId))
            throw new AccessDeniedException("O usuário não tem permissão para acessar este recurso.");

        int marked = 0;
        LocalDateTime now = LocalDateTime.now(clock);
        for (var activityEnrollment : enrollmentActivityRepository.findActiveByActivityId(activityId)) {
            if (activityEnrollment.haveCheckIn()) continue;
            activityEnrollment.makeAttendance(now);
            enrollmentActivityRepository.save(activityEnrollment);
            Enrollment enrollment = activityEnrollment.getEnrollment();
            if (!enrollment.haveCheckIn()) {
                enrollment.checkIn(now);
                enrollmentRepository.save(enrollment);
            }
            marked++;
        }
        return marked;
    }
}
