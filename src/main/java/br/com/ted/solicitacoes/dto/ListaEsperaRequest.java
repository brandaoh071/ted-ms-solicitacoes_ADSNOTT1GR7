package br.com.ted.solicitacoes.dto;

import jakarta.validation.constraints.Size;

public record ListaEsperaRequest(@Size(max = 500) String observacao) {
}
