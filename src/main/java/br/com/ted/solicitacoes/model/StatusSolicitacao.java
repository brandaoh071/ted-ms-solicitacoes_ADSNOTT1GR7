package br.com.ted.solicitacoes.model;

import br.com.ted.solicitacoes.exception.RegraDeNegocioException;

public enum StatusSolicitacao {

    AGUARDANDO {
        @Override
        StatusSolicitacao aprovar() {
            return MATRICULADA;
        }

        @Override
        StatusSolicitacao enviarParaListaDeEspera() {
            return LISTA_ESPERA;
        }
    },

    LISTA_ESPERA {
        @Override
        StatusSolicitacao aprovar() {
            return MATRICULADA;
        }

        @Override
        StatusSolicitacao enviarParaListaDeEspera() {
            throw new RegraDeNegocioException("A solicitação já está na lista de espera");
        }
    },

    MATRICULADA {
        @Override
        StatusSolicitacao aprovar() {
            throw new RegraDeNegocioException("A solicitação já foi aprovada e o discente está matriculado");
        }

        @Override
        StatusSolicitacao enviarParaListaDeEspera() {
            throw new RegraDeNegocioException("Uma solicitação aprovada não pode voltar para a lista de espera");
        }
    };

    abstract StatusSolicitacao aprovar();

    abstract StatusSolicitacao enviarParaListaDeEspera();

    public boolean pendenteDeValidacao() {
        return this != MATRICULADA;
    }
}
