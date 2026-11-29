package br.com.ted.solicitacoes.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Substitui PessoasApi, EstruturaApi e DisciplinasApi do monólito: busca os dados pelo Gateway,
 * repassando o header Authorization de quem chamou este serviço.
 */
@Component
public class GatewayClient {

    private static final Logger log = LoggerFactory.getLogger(GatewayClient.class);

    public record DiscenteResumo(Long id, String matricula, String nomeCompleto, Long cursoId, String status) {
        public boolean ativo() {
            return "ATIVO".equals(status);
        }
    }

    public record DocenteResumo(Long id, String matricula, Long centroAcademicoId, String status) {
        public boolean ativo() {
            return "ATIVO".equals(status);
        }
    }

    public record CursoResumo(Long id, String sigla, Long centroAcademicoId) {
    }

    public record DisciplinaResumo(Long id, String sigla, String descricao, Integer cargaHoraria, String status) {
        public boolean ativa() {
            return "ATIVO".equals(status);
        }
    }

    private final RestClient rest;

    public GatewayClient(RestClient.Builder builder, @Value("${gateway.url}") String gatewayUrl) {
        this.rest = builder.baseUrl(gatewayUrl).build();
    }

    /** Discente vinculado ao usuário do token (vazio se não houver, ou se o perfil não for USUARIO). */
    public Optional<DiscenteResumo> discenteLogado() {
        return get(ParameterizedTypeReference.forType(DiscenteResumo.class), "/api/discentes/me");
    }

    /** Docente vinculado ao usuário do token. */
    public Optional<DocenteResumo> docenteLogado() {
        return get(ParameterizedTypeReference.forType(DocenteResumo.class), "/api/docentes/me");
    }

    /** Auditoria em nome do usuário do token; falha só gera aviso, não desfaz a operação. */
    public void auditar(String acao, Long idRegistro, String detalhes) {
        try {
            rest.post().uri("/api/auditoria/eventos")
                    .headers(h -> autorizacaoDoChamador().ifPresent(a -> h.set(HttpHeaders.AUTHORIZATION, a)))
                    .body(Map.of("acao", acao, "entidade", "Solicitacao", "idRegistro", idRegistro, "detalhes", detalhes))
                    .retrieve().toBodilessEntity();
        } catch (RuntimeException e) {
            log.warn("Não foi possível registrar auditoria {} da solicitação {}: {}", acao, idRegistro, e.getMessage());
        }
    }

    public Map<Long, DiscenteResumo> discentes(Collection<Long> ids) {
        return porId(ids, id -> get(ParameterizedTypeReference.forType(DiscenteResumo.class), "/api/discentes/{id}", id));
    }

    public Optional<CursoResumo> curso(Long id) {
        return get(ParameterizedTypeReference.forType(CursoResumo.class), "/api/cursos/{id}", id);
    }

    public Map<Long, CursoResumo> cursos(Collection<Long> ids) {
        return porId(ids, this::curso);
    }

    // shortcut: uma chamada por disciplina (o Gateway não tem busca por lista de ids), criar /api/disciplinas?ids= se a fila ficar lenta
    public Map<Long, DisciplinaResumo> disciplinas(Collection<Long> ids) {
        return porId(ids, id -> get(ParameterizedTypeReference.forType(DisciplinaResumo.class), "/api/disciplinas/{id}", id));
    }

    private <T> Map<Long, T> porId(Collection<Long> ids, Function<Long, Optional<T>> busca) {
        return ids.stream().distinct()
                .map(id -> Map.entry(id, busca.apply(id)))
                .filter(e -> e.getValue().isPresent())
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().get()));
    }

    /** Vazio em 404 (como os Optional do monólito) e em 403 (perfil do chamador não pode ler aquele recurso). */
    private <T> Optional<T> get(ParameterizedTypeReference<T> tipo, String uri, Object... variaveis) {
        return Optional.ofNullable(rest.get().uri(uri, variaveis)
                .headers(h -> autorizacaoDoChamador().ifPresent(a -> h.set(HttpHeaders.AUTHORIZATION, a)))
                .exchange((req, res) -> {
                    int status = res.getStatusCode().value();
                    if (status == 404 || status == 403) {
                        if (status == 403) {
                            log.warn("Gateway negou {} para o perfil do chamador", req.getURI());
                        }
                        return null;
                    }
                    if (res.getStatusCode().isError()) {
                        throw new IllegalStateException("Gateway respondeu " + status + " em " + req.getURI());
                    }
                    return res.bodyTo(tipo);
                }));
    }

    private static Optional<String> autorizacaoDoChamador() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes atributos
                ? Optional.ofNullable(atributos.getRequest().getHeader(HttpHeaders.AUTHORIZATION))
                : Optional.empty();
    }
}
