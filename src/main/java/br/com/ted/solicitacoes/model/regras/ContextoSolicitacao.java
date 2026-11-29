package br.com.ted.solicitacoes.model.regras;

import br.com.ted.solicitacoes.model.ItemSolicitado;

import java.util.List;
import java.util.Map;

public record ContextoSolicitacao(
        List<ItemSolicitado> itens,
        Map<Long, Boolean> disciplinasAtivas,
        boolean jaSolicitouNoSemestre,
        String semestreReferencia) {
}
