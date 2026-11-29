package br.com.ted.solicitacoes.exception;

/** Perfil sem permissão para a ação. Vira HTTP 403. */
public class AcessoNegadoException extends RuntimeException {
    public AcessoNegadoException(String mensagem) {
        super(mensagem);
    }
}
