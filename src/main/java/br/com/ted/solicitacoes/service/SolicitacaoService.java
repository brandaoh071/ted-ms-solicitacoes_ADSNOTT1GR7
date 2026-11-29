package br.com.ted.solicitacoes.service;

import br.com.ted.solicitacoes.client.GatewayClient;
import br.com.ted.solicitacoes.client.GatewayClient.CursoResumo;
import br.com.ted.solicitacoes.client.GatewayClient.DiscenteResumo;
import br.com.ted.solicitacoes.client.GatewayClient.DisciplinaResumo;
import br.com.ted.solicitacoes.client.GatewayClient.DocenteResumo;
import br.com.ted.solicitacoes.dto.ItemSolicitacaoRequest;
import br.com.ted.solicitacoes.dto.PaginaResponse;
import br.com.ted.solicitacoes.dto.SemestreResponse;
import br.com.ted.solicitacoes.dto.SolicitacaoRequest;
import br.com.ted.solicitacoes.dto.SolicitacaoResponse;
import br.com.ted.solicitacoes.exception.AcessoNegadoException;
import br.com.ted.solicitacoes.exception.RecursoNaoEncontradoException;
import br.com.ted.solicitacoes.exception.RegraDeNegocioException;
import br.com.ted.solicitacoes.model.ItemSolicitado;
import br.com.ted.solicitacoes.model.SemestreReferencia;
import br.com.ted.solicitacoes.model.Solicitacao;
import br.com.ted.solicitacoes.model.StatusSolicitacao;
import br.com.ted.solicitacoes.model.regras.ContextoSolicitacao;
import br.com.ted.solicitacoes.model.regras.RegraSolicitacao;
import br.com.ted.solicitacoes.repository.SolicitacaoRepository;
import br.com.ted.solicitacoes.security.UsuarioToken;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Porte do SolicitacaoService do monólito. PessoasApi/EstruturaApi/DisciplinasApi viraram chamadas ao Gateway
 * (GatewayClient) e o UsuarioLogado vem do JWT (UsuarioToken).
 */
@Service
public class SolicitacaoService {

    private static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter FORMATO_DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(BRASILIA);
    private static final Sort ORDEM_DE_RECEBIMENTO = Sort.by("dataSolicitacao", "id");

    private final SolicitacaoRepository solicitacoes;
    private final List<RegraSolicitacao> regras;
    private final GatewayClient gateway;
    private final MontadorDeRespostas montador;

    public SolicitacaoService(SolicitacaoRepository solicitacoes, List<RegraSolicitacao> regras,
                              GatewayClient gateway, MontadorDeRespostas montador) {
        this.solicitacoes = solicitacoes;
        this.regras = regras;
        this.gateway = gateway;
        this.montador = montador;
    }

    @Transactional(readOnly = true)
    public SemestreResponse semestreAtual(UsuarioToken usuario) {
        String semestre = semestreReferencia();
        DiscenteResumo discente = discenteLogado();
        return new SemestreResponse(semestre,
                solicitacoes.existsByDiscenteIdAndSemestreReferencia(discente.id(), semestre));
    }

    @Transactional
    public SolicitacaoResponse enviar(SolicitacaoRequest request, UsuarioToken usuario) {
        DiscenteResumo discente = discenteLogado();
        CursoResumo curso = gateway.curso(discente.cursoId())
                .orElseThrow(() -> new RecursoNaoEncontradoException("Curso", discente.cursoId()));
        String semestre = semestreReferencia();
        List<ItemSolicitado> itens = request.itens().stream()
                .map(i -> new ItemSolicitado(i.disciplinaId(), i.prioridade()))
                .toList();
        Map<Long, Boolean> disciplinasAtivas = gateway.disciplinas(
                        request.itens().stream().map(ItemSolicitacaoRequest::disciplinaId).collect(Collectors.toSet()))
                .values().stream()
                .collect(Collectors.toMap(DisciplinaResumo::id, DisciplinaResumo::ativa));
        ContextoSolicitacao contexto = new ContextoSolicitacao(itens, disciplinasAtivas,
                solicitacoes.existsByDiscenteIdAndSemestreReferencia(discente.id(), semestre), semestre);

        List<String> violacoes = regras.stream()
                .map(regra -> regra.verificar(contexto))
                .flatMap(Optional::stream)
                .toList();
        if (!violacoes.isEmpty()) {
            throw new RegraDeNegocioException(violacoes);
        }

        Solicitacao solicitacao = solicitacoes.save(
                new Solicitacao(discente.id(), curso.id(), curso.centroAcademicoId(), semestre, itens));
        gateway.auditar("ENVIAR_SOLICITACAO", solicitacao.getId(),
                "Semestre " + semestre + " com " + itens.size() + " disciplinas");
        return montador.montar(solicitacao, false);
    }

    @Transactional(readOnly = true)
    public PaginaResponse<SolicitacaoResponse> minhas(Pageable pageable, UsuarioToken usuario) {
        DiscenteResumo discente = discenteLogado();
        Pageable ordenado = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "dataSolicitacao"));
        return pagina(solicitacoes.findByDiscenteId(discente.id(), ordenado));
    }

    @Transactional(readOnly = true)
    public PaginaResponse<SolicitacaoResponse> fila(StatusSolicitacao status, String semestre, Pageable pageable,
                                                    UsuarioToken usuario) {
        Long centroAcademicoId = centroAcademicoDoValidador(usuario).orElse(null);
        String semestreFiltro = semestre == null || semestre.isBlank() ? null : semestre;
        Specification<Solicitacao> filtro = (root, query, cb) -> {
            List<Predicate> condicoes = new ArrayList<>();
            if (status != null) {
                condicoes.add(cb.equal(root.get("status"), status));
            }
            if (semestreFiltro != null) {
                condicoes.add(cb.equal(root.get("semestreReferencia"), semestreFiltro));
            }
            if (centroAcademicoId != null) {
                condicoes.add(cb.equal(root.get("centroAcademicoId"), centroAcademicoId));
            }
            return cb.and(condicoes.toArray(Predicate[]::new));
        };
        Pageable ordenado = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), ORDEM_DE_RECEBIMENTO);
        return pagina(solicitacoes.findAll(filtro, ordenado));
    }

    @Transactional(readOnly = true)
    public SolicitacaoResponse buscar(Long id, UsuarioToken usuario) {
        Solicitacao solicitacao = buscarEntidade(id);
        boolean dono = usuario.possuiPerfil("USUARIO") && gateway.discenteLogado()
                .map(d -> d.id().equals(solicitacao.getDiscenteId()))
                .orElse(false);
        if (!dono) {
            verificarPermissaoDeValidacao(solicitacao, usuario);
        }
        return montador.montar(solicitacao, proximasDaFila(List.of(solicitacao)).contains(id));
    }

    @Transactional
    public SolicitacaoResponse aprovar(Long id, UsuarioToken usuario) {
        Solicitacao solicitacao = solicitacaoParaValidar(id, usuario);
        solicitacao.aprovar(usuario.login());
        gateway.auditar("VALIDAR_SOLICITACAO", solicitacao.getId(), "Aprovada: status MATRICULADA");
        return montador.montar(solicitacao, false);
    }

    @Transactional
    public SolicitacaoResponse enviarParaListaDeEspera(Long id, String observacao, UsuarioToken usuario) {
        Solicitacao solicitacao = solicitacaoParaValidar(id, usuario);
        solicitacao.enviarParaListaDeEspera(usuario.login(), observacao);
        gateway.auditar("VALIDAR_SOLICITACAO", solicitacao.getId(),
                "Enviada para LISTA_ESPERA" + (observacao == null || observacao.isBlank() ? "" : ": " + observacao));
        return montador.montar(solicitacao, false);
    }

    private Solicitacao solicitacaoParaValidar(Long id, UsuarioToken usuario) {
        Solicitacao solicitacao = buscarEntidade(id);
        verificarPermissaoDeValidacao(solicitacao, usuario);
        if (solicitacao.getStatus().pendenteDeValidacao()) {
            primeiraDaFila(solicitacao.getCentroAcademicoId(), solicitacao.getStatus())
                    .filter(primeira -> !primeira.getId().equals(solicitacao.getId()))
                    .ifPresent(primeira -> {
                        throw new RegraDeNegocioException("As solicitações são validadas por ordem de recebimento. "
                                + "Valide antes a solicitação nº " + primeira.getId() + ", recebida em "
                                + FORMATO_DATA.format(primeira.getDataSolicitacao()));
                    });
        }
        return solicitacao;
    }

    private void verificarPermissaoDeValidacao(Solicitacao solicitacao, UsuarioToken usuario) {
        if (usuario.ehAdministrador()) {
            return;
        }
        boolean mesmoCentro = usuario.possuiPerfil("COLABORADOR") && centroAcademicoDoValidador(usuario)
                .map(ca -> ca.equals(solicitacao.getCentroAcademicoId()))
                .orElse(false);
        if (!mesmoCentro) {
            throw new AcessoNegadoException("Solicitação de outro centro acadêmico");
        }
    }

    private Optional<Long> centroAcademicoDoValidador(UsuarioToken usuario) {
        if (usuario.ehAdministrador()) {
            return Optional.empty();
        }
        return Optional.of(gateway.docenteLogado()
                .filter(DocenteResumo::ativo)
                .map(DocenteResumo::centroAcademicoId)
                .orElseThrow(() -> new AcessoNegadoException("Somente docentes ativos validam solicitações")));
    }

    private DiscenteResumo discenteLogado() {
        return gateway.discenteLogado()
                .filter(DiscenteResumo::ativo)
                .orElseThrow(() -> new AcessoNegadoException("Somente discentes ativos podem solicitar disciplinas"));
    }

    private Solicitacao buscarEntidade(Long id) {
        return solicitacoes.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Solicitação", id));
    }

    private Optional<Solicitacao> primeiraDaFila(Long centroAcademicoId, StatusSolicitacao status) {
        return solicitacoes.findFirstByCentroAcademicoIdAndStatusOrderByDataSolicitacaoAscIdAsc(
                centroAcademicoId, status);
    }

    private Set<Long> proximasDaFila(Collection<Solicitacao> lista) {
        return lista.stream()
                .filter(s -> s.getStatus().pendenteDeValidacao())
                .map(s -> new FilaDoCentro(s.getCentroAcademicoId(), s.getStatus()))
                .distinct()
                .map(fila -> primeiraDaFila(fila.centroAcademicoId(), fila.status()))
                .flatMap(Optional::stream)
                .map(Solicitacao::getId)
                .collect(Collectors.toSet());
    }

    private record FilaDoCentro(Long centroAcademicoId, StatusSolicitacao status) {
    }

    private PaginaResponse<SolicitacaoResponse> pagina(Page<Solicitacao> pagina) {
        Map<Long, SolicitacaoResponse> respostas = montador.montarTodas(pagina.getContent(),
                        proximasDaFila(pagina.getContent())).stream()
                .collect(Collectors.toMap(SolicitacaoResponse::id, Function.identity()));
        return PaginaResponse.de(pagina, s -> respostas.get(s.getId()));
    }

    private String semestreReferencia() {
        return SemestreReferencia.subsequente(LocalDate.now(BRASILIA));
    }
}
