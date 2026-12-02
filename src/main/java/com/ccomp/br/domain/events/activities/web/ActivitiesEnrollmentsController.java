package com.ccomp.br.domain.events.activities.web;

import com.ccomp.br.domain.events.activities.dto.ActivityDTO;
import com.ccomp.br.domain.events.enrollments.dto.UserActivitySummaryDTO;
import com.ccomp.br.domain.events.shared.application.ActivitiesEnrollmentsServices;
import com.ccomp.br.shared.dto.MessageResponse;
import com.ccomp.br.shared.exceptions.UserNotFoundException;
import com.ccomp.br.shared.utils.CursorPage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;
import java.util.UUID;

@Tag(name = "events/activities/enrollments (Participantes da Atividade)")
@RestController
@RequestMapping("api/events")
public class ActivitiesEnrollmentsController {
    private final ActivitiesEnrollmentsServices activitiesEnrollmentsServices;

    public ActivitiesEnrollmentsController(ActivitiesEnrollmentsServices activitiesEnrollmentsServices) {
        this.activitiesEnrollmentsServices = activitiesEnrollmentsServices;
    }

    @Operation(summary = "Inscreve-se em uma atividade", description = "Realiza a inscrição do usuário autenticado em uma atividade específica. O usuário já deve estar inscrito no evento principal.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Inscrição na atividade realizada com sucesso"),
            @ApiResponse(responseCode = "401", description = "Usuário não autenticado"),
            @ApiResponse(responseCode = "404", description = "Atividade não encontrada"),
            @ApiResponse(responseCode = "409", description = "Conflito de inscrição. Quando houver conflito de horário, a resposta inclui o array conflicts com todas as atividades inscritas que se sobrepõem à atividade solicitada.")
    })
    @PostMapping("/activities/{activityId}/subscribe")
    public ResponseEntity<MessageResponse> subscribeToActivity(
            @PathVariable Long activityId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(activitiesEnrollmentsServices.inscribe(extractUserId(jwt), activityId));
    }

    @Operation(summary = "Inscreve uma pessoa do evento em uma atividade",
            description = "Operação de gerência. A inscrição no evento precisa estar ativa e pertencer ao mesmo evento da atividade. Respeita capacidade e conflitos de horário configurados.")
    @PostMapping("/activities/{activityId}/enrollments/{enrollmentId}")
    public ResponseEntity<MessageResponse> enrollParticipant(
            @PathVariable Long activityId,
            @PathVariable Long enrollmentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID managerId = Optional.ofNullable(jwt).map(Jwt::getSubject).map(UUID::fromString)
                .orElseThrow(() -> new UserNotFoundException("O usuário precisa estar autenticado."));
        return ResponseEntity.ok(activitiesEnrollmentsServices.enrollParticipant(managerId, activityId, enrollmentId));
    }

    @Operation(summary = "Cancela a inscrição de uma pessoa em uma atividade",
            description = "Operação de gerência. Preserva o vínculo e eventual presença registrada, mas retira a inscrição da contagem ativa e impede novos check-ins e certificados da atividade até que um gerente a reative.")
    @DeleteMapping("/activities/{activityId}/enrollments/{enrollmentId}")
    public ResponseEntity<MessageResponse> cancelParticipantEnrollment(
            @PathVariable Long activityId,
            @PathVariable Long enrollmentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID managerId = Optional.ofNullable(jwt).map(Jwt::getSubject).map(UUID::fromString)
                .orElseThrow(() -> new UserNotFoundException("O usuário precisa estar autenticado."));
        return ResponseEntity.ok(activitiesEnrollmentsServices.cancelEnrollment(managerId, activityId, enrollmentId));
    }

    @Operation(summary = "Reativa uma inscrição cancelada em uma atividade",
            description = "Operação de gerência. Reativa o vínculo existente, sujeito à capacidade e às regras de conflito de horário da atividade.")
    @PostMapping("/activities/{activityId}/enrollments/{enrollmentId}/restore")
    public ResponseEntity<MessageResponse> restoreParticipantEnrollment(
            @PathVariable Long activityId,
            @PathVariable Long enrollmentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID managerId = Optional.ofNullable(jwt).map(Jwt::getSubject).map(UUID::fromString)
                .orElseThrow(() -> new UserNotFoundException("O usuário precisa estar autenticado."));
        return ResponseEntity.ok(activitiesEnrollmentsServices.restoreEnrollment(managerId, activityId, enrollmentId));
    }

    @Operation(summary = "Cancela inscrição em uma atividade", description = "Remove a inscrição do usuário autenticado em uma atividade específica.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Inscrição removida com sucesso"),
            @ApiResponse(responseCode = "401", description = "Usuário não autenticado"),
            @ApiResponse(responseCode = "404", description = "Inscrição na atividade não encontrada")
    })
    @DeleteMapping("/activities/{activityId}/unsubscribe")
    public ResponseEntity<MessageResponse> unsubscribeFromActivity(
            @PathVariable Long activityId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(activitiesEnrollmentsServices.unsubscribe(extractUserId(jwt), activityId));
    }

    @Operation(
            summary = "Lista os inscritos de uma atividade",
            description = "Retorna uma lista paginada (por cursor) dos usuários com vínculo na atividade, inclusive vínculos cancelados. Cada item informa `canceled` para o cancelamento específico da atividade e `eventEnrollmentStatus` (CONFIRMED, CHECKED_IN, CANCELED ou BANNED) para o estado da inscrição no evento. O acesso é restrito a administradores do sistema, ao dono do evento ou aos editores autorizados."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Página de inscritos retornada com sucesso"),
            @ApiResponse(responseCode = "401", description = "Usuário não autenticado"),
            @ApiResponse(responseCode = "403", description = "Acesso negado (Requer permissão de gerência no evento)"),
            @ApiResponse(responseCode = "404", description = "Atividade ou Evento não encontrado")
    })
    @GetMapping("/activities/{activityId}/enrollments")
    public ResponseEntity<CursorPage<UserActivitySummaryDTO>> getActivityEnrollments(
            @PathVariable Long activityId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String searchTerm,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(
                activitiesEnrollmentsServices.findAllUsersFromActivity(
                        extractUserId(jwt), activityId, cursor, pageSize, searchTerm)
        );
    }

    @Operation(
            summary = "Lista as atividades do evento nas quais o usuário autenticado está inscrito",
            description = "Retorna uma lista paginada por cursor de todas as atividades de um determinado evento nas quais o usuário logado possui inscrição ativa."
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Lista de atividades inscritas retornada com sucesso"
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "Usuário não autenticado"
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "Evento não encontrado"
            )
    })
    @GetMapping("/{eventId}/activities/my-subscriptions")
    public ResponseEntity<CursorPage<ActivityDTO>> getMySubscribedActivities(
            @Parameter(description = "ID do evento", example = "1")
            @PathVariable Long eventId,

            @Parameter(description = "Cursor codificado em Base64 para paginação", example = "eyJkaXNwbGF5T3JkZXIiOjEsImlkIjo1fQ==")
            @RequestParam(required = false) String cursor,

            @Parameter(description = "Quantidade máxima de registros por página (máximo 50)", example = "10")
            @RequestParam(defaultValue = "10") int pageSize,

            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(
                activitiesEnrollmentsServices.listSubscriptionsByCursor(
                        extractUserId(jwt), eventId, cursor, pageSize)
        );
    }

    @Operation(summary = "Lista atividades em que um usuário está inscrito",
            description = "Operação de gerência. Retorna as atividades de um evento com inscrição ativa do usuário informado; exige permissão para editar o evento.")
    @GetMapping("/{eventId}/users/{userId}/activities/subscriptions")
    public ResponseEntity<CursorPage<ActivityDTO>> getUserSubscribedActivities(
            @PathVariable Long eventId, @PathVariable UUID userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "10") int pageSize,
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(activitiesEnrollmentsServices.listUserSubscriptionsByCursor(
                extractUserId(jwt), eventId, userId, cursor, pageSize));
    }

    @Operation(
            summary = "Lista atividades do usuário em conflito de horário",
            description = "Retorna uma lista paginada (por cursor) das atividades nas quais o usuário autenticado já está inscrito e que possuem sobreposição de horário com a atividade especificada."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Lista de atividades conflitantes retornada com sucesso"),
            @ApiResponse(responseCode = "401", description = "Usuário não autenticado"),
            @ApiResponse(responseCode = "404", description = "Atividade não encontrada")
    })
    @GetMapping("/activities/{activityId}/conflicts")
    public ResponseEntity<CursorPage<ActivityDTO>> getConflictingActivities(
            @PathVariable Long activityId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "10") int pageSize,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(
                activitiesEnrollmentsServices.listConflictingActivities(extractUserId(jwt),
                        activityId, cursor, pageSize)
        );
    }

    private UUID extractUserId(Jwt jwt) {
        return Optional.ofNullable(jwt)
                .map(Jwt::getSubject)
                .map(UUID::fromString)
                .orElseThrow(() -> new UserNotFoundException("O usuário precisa estar autenticado."));
    }
}
