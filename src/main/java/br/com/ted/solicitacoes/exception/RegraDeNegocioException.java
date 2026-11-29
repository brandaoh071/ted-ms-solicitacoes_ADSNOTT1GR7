package br.com.ted.solicitacoes.exception;

import java.util.List;

/** Regra de negócio violada. Vira HTTP 422 (com "violacoes" quando vierem várias regras). */
public class RegraDeNegocioException extends RuntimeException {

    private final List<String> violacoes;

    public RegraDeNegocioException(String mensagem) {
        super(mensagem);
        this.violacoes = null;
    }

    public RegraDeNegocioException(List<String> violacoes) {
        super(String.join("; ", violacoes));
        this.violacoes = List.copyOf(violacoes);
    }

    public List<String> getViolacoes() {
        return violacoes;
    }
}
