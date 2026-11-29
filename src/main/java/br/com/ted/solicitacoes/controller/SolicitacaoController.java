package br.com.ted.solicitacoes.controller;

import br.com.ted.solicitacoes.dto.ListaEsperaRequest;
import br.com.ted.solicitacoes.dto.PaginaResponse;
import br.com.ted.solicitacoes.dto.SemestreResponse;
import br.com.ted.solicitacoes.dto.SolicitacaoRequest;
import br.com.ted.solicitacoes.dto.SolicitacaoResponse;
import br.com.ted.solicitacoes.exception.AcessoNegadoException;
import br.com.ted.solicitacoes.model.StatusSolicitacao;
import br.com.ted.solicitacoes.security.JwtService;
import br.com.ted.solicitacoes.security.UsuarioToken;
import br.com.ted.solicitacoes.service.SolicitacaoService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;

/** Mesmo contrato do SolicitacaoController do monólito; os @PreAuthorize viraram {@link #exigir}. */
@RestController
@RequestMapping("/api/solicitacoes") // mesmo path do monólito — não alterar
public class SolicitacaoController {

    private final SolicitacaoService service;
    private final JwtService jwtService;

    public SolicitacaoController(SolicitacaoService service, JwtService jwtService) {
        this.service = service;
        this.jwtService = jwtService;
    }

    @GetMapping("/semestre")
    public SemestreResponse semestre(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return service.semestreAtual(exigir(auth, "USUARIO"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SolicitacaoResponse enviar(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                      @Valid @RequestBody SolicitacaoRequest request) {
        return service.enviar(request, exigir(auth, "USUARIO"));
    }

    @GetMapping("/minhas")
    public PaginaResponse<SolicitacaoResponse> minhas(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PageableDefault(size = 20) Pageable pageable) {
        return service.minhas(pageable, exigir(auth, "USUARIO"));
    }

    @GetMapping
    public PaginaResponse<SolicitacaoResponse> fila(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestParam(required = false) StatusSolicitacao status,
            @RequestParam(required = false) String semestre,
            @PageableDefault(size = 20) Pageable pageable) {
        return service.fila(status, semestre, pageable, exigir(auth, "ADMIN", "COLABORADOR"));
    }

    @GetMapping("/{id}")
    public SolicitacaoResponse buscar(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                      @PathVariable Long id) {
        return service.buscar(id, jwtService.usuarioObrigatorio(auth));
    }

    @PatchMapping("/{id}/aprovar")
    public SolicitacaoResponse aprovar(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                       @PathVariable Long id) {
        return service.aprovar(id, exigir(auth, "ADMIN", "COLABORADOR"));
    }

    @PatchMapping("/{id}/lista-espera")
    public SolicitacaoResponse enviarParaListaDeEspera(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ListaEsperaRequest request) {
        return service.enviarParaListaDeEspera(id, request == null ? null : request.observacao(),
                exigir(auth, "ADMIN", "COLABORADOR"));
    }

    /** Equivale a @PreAuthorize("hasAnyRole(...)"): 401 sem token válido, 403 sem nenhum dos perfis. */
    private UsuarioToken exigir(String authorization, String... perfis) {
        UsuarioToken usuario = jwtService.usuarioObrigatorio(authorization);
        if (Arrays.stream(perfis).noneMatch(usuario::possuiPerfil)) {
            throw new AcessoNegadoException("Perfil sem permissão");
        }
        return usuario;
    }
}
