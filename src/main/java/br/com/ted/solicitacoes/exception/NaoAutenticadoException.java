package br.com.ted.solicitacoes.exception;

/** Token ausente, malformado, expirado ou com assinatura inválida. Vira HTTP 401. */
public class NaoAutenticadoException extends RuntimeException {
    public NaoAutenticadoException(String mensagem) {
        super(mensagem);
    }
}
