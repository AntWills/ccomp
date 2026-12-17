package com.ccomp.br.domain.events.activities.web;

import java.util.Optional;
import java.util.UUID;

import com.ccomp.br.domain.events.activities.dto.*;
import com.ccomp.br.domain.events.activities.application.ActivityServices;
import com.ccomp.br.domain.events.shared.dto.CapacityUpdateRequest;
import com.ccomp.br.shared.dto.MessageResponse;
import com.ccomp.br.shared.exceptions.UserNotFoundException;
import com.ccomp.br.shared.utils.CursorPage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@Tag(name = "events/activities (Atividades)")
@RestController
@RequestMapping("api/events")
public class ActivitiesController {
    private final ActivityServices activityServices;

    public ActivitiesController(ActivityServices activityServices) {
        this.activityServices = activityServices;
    }

    @Operation(summary = "Lista as atividades de um evento", description = "Retorna uma lista paginada (por cursor) de todas as atividades associadas a um evento específico. start_date e end_date são horários locais interpretados no time_zone do evento pai; a resposta inclui time_zone. Acesso restrito a eventos abertos, dono do evento, editores ou administradores.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Atividades retornadas com sucesso"),
            @ApiResponse(responseCode = "403", description = "Acesso negado"),
            @ApiResponse(responseCode = "404", description = "Evento não encontrado")
    })
    @GetMapping("/{eventId}/activities")
    @SecurityRequirements
    public ResponseEntity<CursorPage<EventActivityDTO>> getActivities(
            @PathVariable Long eventId,
            @RequestParam(required = false) String cursor,
            @AuthenticationPrincipal Jwt jwt) {
        UUID userId = jwt != null ? UUID.fromString(jwt.getSubject()) : null;
        return ResponseEntity.ok(activityServices.searchByCursor(eventId, cursor, userId));
    }

    @Operation(summary = "Cria uma nova atividade", description = "Cria uma nova atividade para um evento específico. O cronograma é informado ao atualizar a atividade; start_date e end_date são horários locais no time_zone do evento pai e não devem conter offset. As respostas incluem time_zone. Requer autenticação do usuário e dados da atividade.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Atividade criada com sucesso"),
            @ApiResponse(responseCode = "401", description = "Usuário não autenticado"),
            @ApiResponse(responseCode = "404", description = "Evento não encontrado")
    })
    @PostMapping("/{eventId}/activities")
    public ResponseEntity<ActivityDTO> createActivity(
            @PathVariable Long eventId,
            @Valid @RequestBody CreateActivityDTO request, @AuthenticationPrincipal Jwt jwt){
        return ResponseEntity.status(HttpStatus.CREATED).body(
                activityServices.createActivity(extractUserId(jwt), eventId, request)
        );
    }

    @Operation(summary = "Deleta uma atividade", description = "Remove uma atividade existente usando o seu ID. Requer autenticação do usuário.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Atividade removida com sucesso"),
            @ApiResponse(responseCode = "401", description = "Usuário não autenticado"),
            @ApiResponse(responseCode = "404", description = "Atividade não encontrada")
    })
    @DeleteMapping("/activities/{id}")
    public ResponseEntity<MessageResponse> deleteActivity(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        activityServices.deleteActivity(extractUserId(jwt), id);
        return ResponseEntity.ok(new MessageResponse("Atividade removida com sucesso."));
    }

    @Operation(summary = "Atualiza uma atividade", description = "Atualiza os dados de uma atividade existente. start_date e end_date são horários locais no time_zone do evento pai; não envie offset. Permitido ao gestor do evento, a ministrante com vínculo confirmado e conta ativa ou a convidado com conta ativa vinculado à atividade.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Atividade atualizada com sucesso"),
            @ApiResponse(responseCode = "401", description = "Usuário não autenticado"),
            @ApiResponse(responseCode = "403", description = "Usuário sem permissão para atualizar a atividade"),
            @ApiResponse(responseCode = "404", description = "Atividade não encontrada")
    })
    @PatchMapping("/activities/{id}")
    public ResponseEntity<ActivityDTO> updateActivity(
            @PathVariable Long id,
            @Valid @RequestBody UpdateActivityDTO request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(activityServices.updateActivity(extractUserId(jwt), id, request));
    }

    @Operation(summary = "Atualiza a capacidade de inscrições de uma atividade",
            description = "Define o limite máximo como um inteiro maior ou igual a zero. Envie `null` em `maxCapacity` para remover o limite e permitir inscrições sem limite de capacidade. Requer JWT do proprietário do evento, de editor ativo, MODERATOR ou ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Capacidade atualizada"),
            @ApiResponse(responseCode = "400", description = "ID inválido ou capacidade negativa"),
            @ApiResponse(responseCode = "401", description = "Autenticação ausente ou inválida"),
            @ApiResponse(responseCode = "403", description = "Usuário sem permissão para editar a capacidade da atividade"),
            @ApiResponse(responseCode = "404", description = "Atividade ou evento não encontrado")
    })
    @PutMapping("/activities/{activityId}/capacity")
    public ResponseEntity<Void> updateActivityCapacity(
            @PathVariable Long activityId,
            @Valid @RequestBody CapacityUpdateRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        activityServices.updateActivityCapacity(extractUserId(jwt), activityId, request);
        return ResponseEntity.noContent().build();
    }

    private UUID extractUserId(Jwt jwt) {
        return Optional.ofNullable(jwt)
                .map(Jwt::getSubject)
                .map(UUID::fromString)
                .orElseThrow(() -> new UserNotFoundException("O usuário precisa estar autenticado."));
    }
}
