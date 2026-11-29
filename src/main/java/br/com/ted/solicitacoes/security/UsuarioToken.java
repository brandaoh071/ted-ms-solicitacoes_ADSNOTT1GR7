package br.com.ted.solicitacoes.security;

import java.util.Collection;
import java.util.Map;

/**
 * Dados do usuário lidos do JWT (equivale ao UsuarioLogado do monólito).
 *
 * @param login  subject ("sub") do token — o login (matrícula) do usuário
 * @param claims todas as claims ("uid", "perfis" etc.)
 */
public record UsuarioToken(String login, Map<String, Object> claims) {

    public boolean possuiPerfil(String perfil) {
        return claims.get("perfis") instanceof Collection<?> perfis && perfis.contains(perfil);
    }

    public boolean ehAdministrador() {
        return possuiPerfil("ADMIN");
    }
}
