package br.com.ted.solicitacoes.service;

import br.com.ted.solicitacoes.client.GatewayClient;
import br.com.ted.solicitacoes.client.GatewayClient.CursoResumo;
import br.com.ted.solicitacoes.client.GatewayClient.DiscenteResumo;
import br.com.ted.solicitacoes.client.GatewayClient.DisciplinaResumo;
import br.com.ted.solicitacoes.client.GatewayClient.DocenteResumo;
import br.com.ted.solicitacoes.dto.ItemSolicitacaoRequest;
import br.com.ted.solicitacoes.dto.SolicitacaoRequest;
import br.com.ted.solicitacoes.dto.SolicitacaoResponse;
import br.com.ted.solicitacoes.exception.AcessoNegadoException;
import br.com.ted.solicitacoes.exception.RegraDeNegocioException;
import br.com.ted.solicitacoes.model.ItemSolicitado;
import br.com.ted.solicitacoes.model.Solicitacao;
import br.com.ted.solicitacoes.model.StatusSolicitacao;
import br.com.ted.solicitacoes.model.regras.DisciplinasDisponiveis;
import br.com.ted.solicitacoes.model.regras.DisciplinasSemRepeticao;
import br.com.ted.solicitacoes.model.regras.LimiteDePrioridadeMaxima;
import br.com.ted.solicitacoes.model.regras.PrioridadeNoIntervalo;
import br.com.ted.solicitacoes.model.regras.QuantidadeDeDisciplinas;
import br.com.ted.solicitacoes.model.regras.UmaSolicitacaoPorSemestre;
import br.com.ted.solicitacoes.repository.SolicitacaoRepository;
import br.com.ted.solicitacoes.security.UsuarioToken;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SolicitacaoServiceTest {

    private static final UsuarioToken DISCENTE = new UsuarioToken("2024001", Map.of("perfis", List.of("USUARIO")));
    private static final UsuarioToken COLABORADOR = new UsuarioToken("D001", Map.of("perfis", List.of("COLABORADOR")));

    private SolicitacaoRepository repository;
    private GatewayClient gateway;
    private SolicitacaoService service;

    @BeforeEach
    void setUp() {
        repository = mock(SolicitacaoRepository.class);
        gateway = mock(GatewayClient.class);
        when(repository.save(any(Solicitacao.class))).thenAnswer(inv -> {
            ReflectionTestUtils.setField((Object) inv.getArgument(0), "id", 100L); // como o IDENTITY do banco
            return inv.getArgument(0);
        });
        when(gateway.discenteLogado())
                .thenReturn(Optional.of(new DiscenteResumo(7L, "2024001", "Ana", 3L, "ATIVO")));
        when(gateway.docenteLogado()).thenReturn(Optional.of(new DocenteResumo(1L, "D001", 10L, "ATIVO")));
        when(gateway.curso(3L)).thenReturn(Optional.of(new CursoResumo(3L, "ADS", 10L)));
        when(gateway.disciplinas(anyCollection())).thenReturn(Map.of(
                1L, new DisciplinaResumo(1L, "ARQ", "Arquitetura", 60, "ATIVO"),
                2L, new DisciplinaResumo(2L, "BD", "Banco", 60, "ATIVO")));
        service = new SolicitacaoService(repository, List.of(new QuantidadeDeDisciplinas(),
                new DisciplinasSemRepeticao(), new PrioridadeNoIntervalo(), new LimiteDePrioridadeMaxima(),
                new DisciplinasDisponiveis(), new UmaSolicitacaoPorSemestre()), gateway, new MontadorDeRespostas(gateway));
    }

    @Test
    void enviarComecaAguardandoNoCentroDoCurso() {
        SolicitacaoResponse r = service.enviar(pedido(item(1L, 5), item(2L, 3)), DISCENTE);

        assertThat(r.status()).isEqualTo(StatusSolicitacao.AGUARDANDO);
        assertThat(r.discenteId()).isEqualTo(7L);
        assertThat(r.itens()).extracting("sigla").containsExactly("ARQ", "BD");
    }

    @Test
    void enviarJuntaTodasAsRegrasVioladas() {
        when(repository.existsByDiscenteIdAndSemestreReferencia(anyLong(), anyString())).thenReturn(true);

        assertThatThrownBy(() -> service.enviar(pedido(item(9L, 6)), DISCENTE))
                .isInstanceOfSatisfying(RegraDeNegocioException.class,
                        e -> assertThat(e.getViolacoes()).hasSize(4));
    }

    @Test
    void discenteSemCadastroNaoSolicita() {
        when(gateway.discenteLogado()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.semestreAtual(DISCENTE)).isInstanceOf(AcessoNegadoException.class);
    }

    @Test
    void validaSoNaOrdemDeRecebimento() {
        Solicitacao maisAntiga = solicitacao(1L);
        Solicitacao segunda = solicitacao(2L);
        when(repository.findById(2L)).thenReturn(Optional.of(segunda));
        when(repository.findFirstByCentroAcademicoIdAndStatusOrderByDataSolicitacaoAscIdAsc(10L,
                StatusSolicitacao.AGUARDANDO)).thenReturn(Optional.of(maisAntiga));

        assertThatThrownBy(() -> service.aprovar(2L, COLABORADOR))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("Valide antes a solicitação nº 1");
    }

    @Test
    void aprovarAPrimeiraDaFilaMatricula() {
        Solicitacao primeira = solicitacao(1L);
        when(repository.findById(1L)).thenReturn(Optional.of(primeira));
        when(repository.findFirstByCentroAcademicoIdAndStatusOrderByDataSolicitacaoAscIdAsc(10L,
                StatusSolicitacao.AGUARDANDO)).thenReturn(Optional.of(primeira));

        SolicitacaoResponse r = service.aprovar(1L, COLABORADOR);

        assertThat(r.status()).isEqualTo(StatusSolicitacao.MATRICULADA);
        assertThat(r.validadoPor()).isEqualTo("D001");
        assertThatThrownBy(() -> service.aprovar(1L, COLABORADOR)).isInstanceOf(RegraDeNegocioException.class);
    }

    @Test
    void colaboradorDeOutroCentroNaoValida() {
        when(gateway.docenteLogado()).thenReturn(Optional.of(new DocenteResumo(1L, "D001", 99L, "ATIVO")));
        when(repository.findById(1L)).thenReturn(Optional.of(solicitacao(1L)));

        assertThatThrownBy(() -> service.aprovar(1L, COLABORADOR)).isInstanceOf(AcessoNegadoException.class);
    }

    private static Solicitacao solicitacao(Long id) {
        Solicitacao s = new Solicitacao(7L, 3L, 10L, "2027.1",
                List.of(new ItemSolicitado(1L, 5), new ItemSolicitado(2L, 3)));
        ReflectionTestUtils.setField(s, "id", id);
        return s;
    }

    private static SolicitacaoRequest pedido(ItemSolicitacaoRequest... itens) {
        return new SolicitacaoRequest(List.of(itens));
    }

    private static ItemSolicitacaoRequest item(Long disciplinaId, int prioridade) {
        return new ItemSolicitacaoRequest(disciplinaId, prioridade);
    }
}
