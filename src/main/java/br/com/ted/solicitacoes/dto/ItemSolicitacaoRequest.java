package br.com.ted.solicitacoes.dto;

import jakarta.validation.constraints.NotNull;

public record ItemSolicitacaoRequest(@NotNull Long disciplinaId, @NotNull Integer prioridade) {
}
