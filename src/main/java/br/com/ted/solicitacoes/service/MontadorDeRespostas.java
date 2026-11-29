package br.com.ted.solicitacoes.service;

import br.com.ted.solicitacoes.client.GatewayClient;
import br.com.ted.solicitacoes.client.GatewayClient.CursoResumo;
import br.com.ted.solicitacoes.client.GatewayClient.DiscenteResumo;
import br.com.ted.solicitacoes.client.GatewayClient.DisciplinaResumo;
import br.com.ted.solicitacoes.dto.ItemSolicitacaoResponse;
import br.com.ted.solicitacoes.dto.SolicitacaoResponse;
import br.com.ted.solicitacoes.model.ItemSolicitacao;
import br.com.ted.solicitacoes.model.Solicitacao;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
class MontadorDeRespostas {

    private final GatewayClient gateway;

    MontadorDeRespostas(GatewayClient gateway) {
        this.gateway = gateway;
    }

    SolicitacaoResponse montar(Solicitacao solicitacao, boolean proximaDaFila) {
        return montarTodas(List.of(solicitacao), proximaDaFila ? Set.of(solicitacao.getId()) : Set.of()).get(0);
    }

    List<SolicitacaoResponse> montarTodas(Collection<Solicitacao> solicitacoes, Set<Long> proximasDaFila) {
        Map<Long, DiscenteResumo> discentes = gateway.discentes(ids(solicitacoes, Solicitacao::getDiscenteId));
        Map<Long, CursoResumo> cursos = gateway.cursos(ids(solicitacoes, Solicitacao::getCursoId));
        Map<Long, DisciplinaResumo> mapaDisciplinas = gateway.disciplinas(solicitacoes.stream()
                .flatMap(s -> s.getItens().stream())
                .map(ItemSolicitacao::getDisciplinaId)
                .collect(Collectors.toSet()));
        return solicitacoes.stream()
                .map(s -> resposta(s, discentes.get(s.getDiscenteId()), cursos.get(s.getCursoId()), mapaDisciplinas,
                        proximasDaFila.contains(s.getId())))
                .toList();
    }

    private SolicitacaoResponse resposta(Solicitacao s, DiscenteResumo discente, CursoResumo curso,
                                         Map<Long, DisciplinaResumo> mapaDisciplinas, boolean proximaDaFila) {
        List<ItemSolicitacaoResponse> itens = s.getItens().stream()
                .map(i -> item(i, mapaDisciplinas.get(i.getDisciplinaId())))
                .toList();
        return new SolicitacaoResponse(s.getId(), s.getDiscenteId(),
                discente == null ? null : discente.matricula(),
                discente == null ? null : discente.nomeCompleto(),
                s.getCursoId(), curso == null ? null : curso.sigla(),
                s.getSemestreReferencia(), s.getDataSolicitacao(), s.getStatus(), itens,
                s.getValidadoPor(), s.getDataValidacao(), s.getObservacao(), proximaDaFila);
    }

    private ItemSolicitacaoResponse item(ItemSolicitacao item, DisciplinaResumo disciplina) {
        return new ItemSolicitacaoResponse(item.getDisciplinaId(),
                disciplina == null ? null : disciplina.sigla(),
                disciplina == null ? null : disciplina.descricao(),
                disciplina == null ? null : disciplina.cargaHoraria(),
                item.getPrioridade());
    }

    private Collection<Long> ids(Collection<Solicitacao> solicitacoes, Function<Solicitacao, Long> campo) {
        return solicitacoes.stream().map(campo).collect(Collectors.toSet());
    }
}
