package br.com.ted.solicitacoes.model.regras;

import java.util.Optional;

public interface RegraSolicitacao {

    Optional<String> verificar(ContextoSolicitacao contexto);
}
