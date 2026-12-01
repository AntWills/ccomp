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
import com.ccomp.br.domain.events.core.persistence.Event;
import com.ccomp.br.domain.events.core.persistence.EventCache;
import com.ccomp.br.domain.events.enrollments.persistence.EnrollmentActivity; // Assumindo o nome da entidade
import com.ccomp.br.domain.events.enrollments.persistence.Enrollment;
import com.ccomp.br.domain.events.enrollments.persistence.EnrollmentActivityDslRepository;
import com.ccomp.br.domain.events.enrollments.persistence.EnrollmentActivityRepository;
import com.ccomp.br.domain.events.enrollments.persistence.EnrollmentRepository;
import com.ccomp.br.module.qrcode.QRCode;
import com.ccomp.br.shared.exceptions.AccessDeniedException;
import com.ccomp.br.shared.exceptions.ConflictException;
import com.ccomp.br.shared.exceptions.DomainException;
import com.ccomp.br.shared.exceptions.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.MockedStatic;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CheckInServiceTest {
    @Mock private CheckInRepository checkInRepository;
    @Mock private CheckInCache checkInCache;
    @Mock private CheckInMapper checkInMapper;
    @Mock private EventActivityRepository activityRepository;
    @Mock private EnrollmentActivityRepository enrollmentActivityRepository;
    @Mock private EnrollmentRepository enrollmentRepository;
    @Mock private EnrollmentActivityDslRepository enrollmentActivityDslRepository;
    @Mock private EventCache eventCache;
    @Mock private EventAccessPolicy eventAccessPolicy;
    @Mock private RabbitTemplate rabbitTemplate;
    @Spy private Clock clock = Clock.fixed(Instant.parse("2026-11-08T12:10:00Z"), ZoneId.of("America/Sao_Paulo"));

    @InjectMocks
    private CheckInService checkInService;

    private UUID userId;
    private Long activityId;
    private Long eventId;
    private UUID presenceCode;

    private EventActivity activityMock;
    private EventDTO eventDTOMock;
    private CheckInDTO checkInDTOMock;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        activityId = 1L;
        eventId = 10L;
        presenceCode = UUID.randomUUID();

        activityMock = mock(EventActivity.class);
        lenient().when(activityMock.getEvent()).thenReturn(Event.builder().timeZone("America/Sao_Paulo").build());
        lenient().when(activityMock.getTitle()).thenReturn("Atividade de teste");
        eventDTOMock = mock(EventDTO.class);
        checkInDTOMock = mock(CheckInDTO.class);

        // Injetando a property correspondente ao @Value
        ReflectionTestUtils.setField(checkInService, "checkInUrl", "http://frontend.com/checkin");
    }

    @Nested
    @DisplayName("Generate Code - Gerar QRCode de Check-In")
    class GenerateCode {

        @Test
        @DisplayName("Gera QRCode com sucesso aproveitando check-in que já está no cache")
        void generateCode_returnsByteArray_whenCheckInIsInCache() {
            when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
            when(activityMock.getEventId()).thenReturn(eventId);

            when(eventCache.findById(eventId)).thenReturn(Optional.of(eventDTOMock));
            when(eventAccessPolicy.canEdit(eventDTOMock, userId)).thenReturn(true);

            when(checkInCache.findByActivityId(activityId)).thenReturn(Optional.of(checkInDTOMock));
            when(checkInDTOMock.activityId()).thenReturn(activityId);
            when(checkInDTOMock.code()).thenReturn(presenceCode);

            // Mock estático para evitar dependências de renderização de imagem/gráficos no teste unitário
            try (MockedStatic<QRCode> mockedQrCode = mockStatic(QRCode.class)) {
                BufferedImage dummyImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
                mockedQrCode.when(() -> QRCode.generateQRCodeImage(anyString())).thenReturn(dummyImage);
                mockedQrCode.when(() -> QRCode.generateQRCodeImage(anyString(), anyString())).thenReturn(dummyImage);

                byte[] response = checkInService.generateCode(activityId, userId);

                assertThat(response).isNotEmpty();
                verify(checkInRepository, never()).save(any());
            }
        }

        @Test
        @DisplayName("Gera QRCode com sucesso criando um novo check-in quando não existe no cache")
        void generateCode_returnsByteArray_whenCheckInIsNotInCache() {
            CheckIn savedCheckInEntity = mock(CheckIn.class);

            when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
            when(activityMock.getEventId()).thenReturn(eventId);

            when(eventCache.findById(eventId)).thenReturn(Optional.of(eventDTOMock));
            when(eventAccessPolicy.canEdit(eventDTOMock, userId)).thenReturn(true);

            when(checkInCache.findByActivityId(activityId)).thenReturn(Optional.empty());
            when(checkInRepository.save(any(CheckIn.class))).thenReturn(savedCheckInEntity);
            when(checkInMapper.checkInToCheckInDTO(savedCheckInEntity)).thenReturn(checkInDTOMock);

            when(checkInDTOMock.activityId()).thenReturn(activityId);
            when(checkInDTOMock.code()).thenReturn(presenceCode);

            try (MockedStatic<QRCode> mockedQrCode = mockStatic(QRCode.class)) {
                BufferedImage dummyImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
                mockedQrCode.when(() -> QRCode.generateQRCodeImage(anyString())).thenReturn(dummyImage);
                mockedQrCode.when(() -> QRCode.generateQRCodeImage(anyString(), anyString())).thenReturn(dummyImage);

                byte[] response = checkInService.generateCode(activityId, userId);

                assertThat(response).isNotEmpty();
                verify(checkInRepository).save(any(CheckIn.class));
            }
        }

        @Test
        @DisplayName("Lança ResourceNotFoundException quando a atividade não é encontrada")
        void generateCode_throwsResourceNotFoundException_whenActivityDoesNotExist() {
            when(activityRepository.findById(activityId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> checkInService.generateCode(activityId, userId))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessage("Atividade não encontrada.");
        }

        @Test
        @DisplayName("Lança AccessDeniedException quando o usuário não tem permissão de edição do evento")
        void generateCode_throwsAccessDeniedException_whenUserHasNoEditPermission() {
            when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
            when(activityMock.getEventId()).thenReturn(eventId);
            when(eventCache.findById(eventId)).thenReturn(Optional.of(eventDTOMock));

            when(eventAccessPolicy.canEdit(eventDTOMock, userId)).thenReturn(false);

            assertThatThrownBy(() -> checkInService.generateCode(activityId, userId))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessage("O usuário não tem acesso a este recurso.");
        }
    }

    @Nested
    @DisplayName("Check-In - Registrar Presença")
    class CheckInAction {

        @Test
        void managerCanMarkAttendanceManuallyAndTriggersExistingCheckInFlow() {
            Long enrollmentId = 27L;
            EnrollmentActivity activityEnrollment = mock(EnrollmentActivity.class);
            Enrollment enrollment = mock(Enrollment.class);
            when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
            when(activityMock.getEventId()).thenReturn(eventId);
            when(eventCache.findById(eventId)).thenReturn(Optional.of(eventDTOMock));
            when(eventAccessPolicy.canEdit(eventDTOMock, userId)).thenReturn(true);
            when(enrollmentActivityRepository.findByEnrollmentIdAndActivityId(enrollmentId, activityId))
                    .thenReturn(Optional.of(activityEnrollment));
            when(activityEnrollment.getEnrollment()).thenReturn(enrollment);
            when(enrollment.isActive()).thenReturn(true);
            when(activityEnrollment.haveCheckIn()).thenReturn(false);

            checkInService.markAttendanceManually(activityId, enrollmentId, userId);

            verify(activityEnrollment).makeAttendance(LocalDateTime.parse("2026-11-08T09:10:00"));
            verify(enrollmentActivityRepository).save(activityEnrollment);
            verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EXCHANGE_NAME),
                    eq(CheckInChannel.ROUTING), any(CheckInMessageDTO.class));
        }

        @Test
        void managerManualAttendanceIsIdempotent() {
            Long enrollmentId = 27L;
            EnrollmentActivity activityEnrollment = mock(EnrollmentActivity.class);
            Enrollment enrollment = mock(Enrollment.class);
            when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
            when(activityMock.getEventId()).thenReturn(eventId);
            when(eventCache.findById(eventId)).thenReturn(Optional.of(eventDTOMock));
            when(eventAccessPolicy.canEdit(eventDTOMock, userId)).thenReturn(true);
            when(enrollmentActivityRepository.findByEnrollmentIdAndActivityId(enrollmentId, activityId))
                    .thenReturn(Optional.of(activityEnrollment));
            when(activityEnrollment.getEnrollment()).thenReturn(enrollment);
            when(enrollment.isActive()).thenReturn(true);
            when(activityEnrollment.haveCheckIn()).thenReturn(true);

            checkInService.markAttendanceManually(activityId, enrollmentId, userId);

            verify(enrollmentActivityRepository, never()).save(any());
            verifyNoInteractions(rabbitTemplate);
        }

        @Test
        @DisplayName("Realiza o check-in com sucesso, envia mensagem pro RabbitMQ e salva")
        void checkIn_processesSuccessfully_whenDataIsValid() {
            EnrollmentActivity enrollmentMock = mock(EnrollmentActivity.class);

            when(checkInCache.findByActivityId(activityId)).thenReturn(Optional.of(checkInDTOMock));
            when(checkInDTOMock.checkCode(presenceCode)).thenReturn(true);

            when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
            when(activityMock.isInProgress(any(LocalDateTime.class))).thenReturn(true);

            when(enrollmentActivityDslRepository.findByUserIdAndActivityId(userId, activityId))
                    .thenReturn(Optional.of(enrollmentMock));
            when(enrollmentMock.haveCheckIn()).thenReturn(false);

            checkInService.checkIn(activityId, userId, presenceCode);

            verify(enrollmentMock).makeAttendance(LocalDateTime.parse("2026-11-08T09:10:00"));
            verify(enrollmentActivityRepository).save(enrollmentMock);
            ArgumentCaptor<CheckInMessageDTO> messageCaptor = ArgumentCaptor.forClass(CheckInMessageDTO.class);
            verify(rabbitTemplate).convertAndSend(anyString(), anyString(), messageCaptor.capture());
            assertThat(messageCaptor.getValue().activityId()).isEqualTo(activityId);
        }

        @Test
        void checkInRejectsEnrollmentCanceledByManager() {
            Enrollment enrollment = Enrollment.builder()
                    .userId(userId)
                    .status(com.ccomp.br.domain.events.enrollments.enums.EnumEnrollmentState.CONFIRMED)
                    .build();
            EnrollmentActivity canceledEnrollment = EnrollmentActivity.builder()
                    .enrollment(enrollment)
                    .canceled(true)
                    .build();

            when(checkInCache.findByActivityId(activityId)).thenReturn(Optional.of(checkInDTOMock));
            when(checkInDTOMock.checkCode(presenceCode)).thenReturn(true);
            when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
            when(activityMock.isInProgress(any(LocalDateTime.class))).thenReturn(true);
            when(enrollmentActivityDslRepository.findByUserIdAndActivityId(userId, activityId))
                    .thenReturn(Optional.of(canceledEnrollment));

            assertThatThrownBy(() -> checkInService.checkIn(activityId, userId, presenceCode))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("cancelada pela equipe");
            verify(enrollmentActivityRepository, never()).save(any());
            verifyNoInteractions(rabbitTemplate);
        }

        @Test
        @DisplayName("Retorna early sem atualizar ou enviar mensagem se o usuário já fez check-in (Idempotência)")
        void checkIn_returnsEarly_whenUserAlreadyCheckedIn() {
            EnrollmentActivity enrollmentMock = mock(EnrollmentActivity.class);

            when(checkInCache.findByActivityId(activityId)).thenReturn(Optional.of(checkInDTOMock));
            when(checkInDTOMock.checkCode(presenceCode)).thenReturn(true);

            when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
            when(activityMock.isInProgress(any(LocalDateTime.class))).thenReturn(true);

            when(enrollmentActivityDslRepository.findByUserIdAndActivityId(userId, activityId))
                    .thenReturn(Optional.of(enrollmentMock));
            when(enrollmentMock.haveCheckIn()).thenReturn(true); // O Usuário já havia registrado

            checkInService.checkIn(activityId, userId, presenceCode);

            // Confirma que não prossegue para salvamento ou envio de mensagem
            verify(enrollmentMock, never()).makeAttendance(LocalDateTime.now());
            verify(enrollmentActivityRepository, never()).save(any());
            verify(rabbitTemplate, never()).convertAndSend(any());
        }

        @Test
        @DisplayName("Lança ResourceNotFoundException se o código de presença cacheado não existir")
        void checkIn_throwsResourceNotFoundException_whenCheckInNotInCache() {
            when(checkInCache.findByActivityId(activityId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> checkInService.checkIn(activityId, userId, presenceCode))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessage("Código inválido.");
        }

        @Test
        @DisplayName("Lança DomainException se o código for inválido (não coincidir)")
        void checkIn_throwsDomainException_whenCodeIsInvalid() {
            when(checkInCache.findByActivityId(activityId)).thenReturn(Optional.of(checkInDTOMock));
            when(checkInDTOMock.checkCode(presenceCode)).thenReturn(false); // Invalida o código

            assertThatThrownBy(() -> checkInService.checkIn(activityId, userId, presenceCode))
                    .isInstanceOf(DomainException.class)
                    .hasMessage("Código inválido");
        }

        @Test
        @DisplayName("Lança DomainException se a atividade não estiver em andamento")
        void checkIn_throwsDomainException_whenActivityIsNotInProgress() {
            when(checkInCache.findByActivityId(activityId)).thenReturn(Optional.of(checkInDTOMock));
            when(checkInDTOMock.checkCode(presenceCode)).thenReturn(true);

            when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
            when(activityMock.isInProgress(any(LocalDateTime.class))).thenReturn(false); // Fora do horário

            assertThatThrownBy(() -> checkInService.checkIn(activityId, userId, presenceCode))
                    .isInstanceOf(DomainException.class)
                    .hasMessage("Não é possível fazer check-in.");
        }

        @Test
        @DisplayName("Lança ResourceNotFoundException se o usuário não estiver matriculado na atividade")
        void checkIn_throwsResourceNotFoundException_whenUserNotEnrolled() {
            when(checkInCache.findByActivityId(activityId)).thenReturn(Optional.of(checkInDTOMock));
            when(checkInDTOMock.checkCode(presenceCode)).thenReturn(true);

            when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
            when(activityMock.isInProgress(any(LocalDateTime.class))).thenReturn(true);

            when(enrollmentActivityDslRepository.findByUserIdAndActivityId(userId, activityId))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> checkInService.checkIn(activityId, userId, presenceCode))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessage("O usuário não está inscrito na atividade.");
        }
    }

    @Test
    void marksEveryActiveUnattendedActivityEnrollmentAndPublishesAttendanceEvents() {
        when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
        when(activityMock.getEventId()).thenReturn(eventId);
        when(eventCache.findById(eventId)).thenReturn(Optional.of(eventDTOMock));
        when(eventAccessPolicy.canEdit(eventDTOMock, userId)).thenReturn(true);
        var confirmedEnrollment = mock(Enrollment.class);
        var anotherConfirmedEnrollment = mock(Enrollment.class);
        when(confirmedEnrollment.haveCheckIn()).thenReturn(false);
        when(anotherConfirmedEnrollment.haveCheckIn()).thenReturn(false);
        var unattended = EnrollmentActivity.builder().enrollmentId(101L).enrollment(confirmedEnrollment).build();
        var alreadyAttended = EnrollmentActivity.builder().enrollmentId(102L).enrollment(mock(Enrollment.class))
                .attendedAt(LocalDateTime.now(clock)).build();
        var anotherUnattended = EnrollmentActivity.builder().enrollmentId(103L)
                .enrollment(anotherConfirmedEnrollment).build();
        when(enrollmentActivityRepository.findActiveByActivityId(activityId))
                .thenReturn(java.util.List.of(unattended, alreadyAttended, anotherUnattended));

        int marked = checkInService.markAllActiveAttendanceManually(activityId, userId);

        assertThat(marked).isEqualTo(2);
        verify(enrollmentActivityRepository).save(unattended);
        verify(enrollmentActivityRepository).save(anotherUnattended);
        verify(enrollmentActivityRepository, never()).save(alreadyAttended);
        verify(confirmedEnrollment).checkIn(any(LocalDateTime.class));
        verify(anotherConfirmedEnrollment).checkIn(any(LocalDateTime.class));
        verify(enrollmentRepository).save(confirmedEnrollment);
        verify(enrollmentRepository).save(anotherConfirmedEnrollment);
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(CheckInMessageDTO.class));
    }

    @Test
    void bulkAttendanceRequiresEventEditPermission() {
        when(activityRepository.findById(activityId)).thenReturn(Optional.of(activityMock));
        when(activityMock.getEventId()).thenReturn(eventId);
        when(eventCache.findById(eventId)).thenReturn(Optional.of(eventDTOMock));
        when(eventAccessPolicy.canEdit(eventDTOMock, userId)).thenReturn(false);

        assertThatThrownBy(() -> checkInService.markAllActiveAttendanceManually(activityId, userId))
                .isInstanceOf(AccessDeniedException.class);
        verify(enrollmentActivityRepository, never()).findActiveByActivityId(any());
    }
}
