package br.com.ted.solicitacoes.dto;

public record ItemSolicitacaoResponse(
        Long disciplinaId,
        String sigla,
        String descricao,
        Integer cargaHoraria,
        int prioridade) {
}
