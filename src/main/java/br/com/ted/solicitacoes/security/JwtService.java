package br.com.ted.solicitacoes.security;

import br.com.ted.solicitacoes.exception.NaoAutenticadoException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

/**
 * Lê o JWT que chega repassado pelo Gateway (header Authorization: Bearer ...).
 *
 * O Gateway já valida o token; aqui a assinatura é conferida de novo com o
 * mesmo jwt.secret (vindo de JWT_SECRET) só para descobrir, com segurança,
 * quem é o usuário (/minhas, criação e avaliação).
 *
 * Aceita HS256/HS384/HS512, que é o que java-jwt (auth0) e jjwt geram com
 * segredo compartilhado. Não depende de biblioteca de JWT.
 */
@Component
public class JwtService {

    private static final String PREFIXO = "Bearer ";
    private static final TypeReference<Map<String, Object>> TIPO_MAPA = new TypeReference<>() {
    };

    private final ObjectMapper objectMapper;
    private final byte[] chave;

    public JwtService(ObjectMapper objectMapper,
                      @Value("${jwt.secret}") String secret,
                      @Value("${jwt.secret-base64:false}") boolean secretEmBase64) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("jwt.secret não configurado: defina a variável de ambiente JWT_SECRET");
        }
        this.objectMapper = objectMapper;
        this.chave = secretEmBase64
                ? Base64.getDecoder().decode(secret.trim())
                : secret.getBytes(StandardCharsets.UTF_8);
    }

    /** Vazio se não veio header Authorization; exceção (401) se veio um token inválido. */
    public Optional<UsuarioToken> usuarioDoHeader(String authorization) {
        if (authorization == null || authorization.isBlank()) {
            return Optional.empty();
        }
        if (!authorization.startsWith(PREFIXO)) {
            throw new NaoAutenticadoException("Header Authorization deve ser 'Bearer <token>'");
        }
        return Optional.of(validar(authorization.substring(PREFIXO.length()).trim()));
    }

    /** Para endpoints que exigem usuário (criar, /minhas). */
    public UsuarioToken usuarioObrigatorio(String authorization) {
        return usuarioDoHeader(authorization)
                .orElseThrow(() -> new NaoAutenticadoException("Token JWT não informado"));
    }

    public UsuarioToken validar(String token) {
        String[] partes = token.split("\\.");
        if (partes.length != 3) {
            throw new NaoAutenticadoException("Token JWT malformado");
        }

        Map<String, Object> header = lerJson(partes[0]);
        String algoritmo = algoritmoJava(String.valueOf(header.get("alg")));

        byte[] esperada = assinar(algoritmo, partes[0] + "." + partes[1]);
        byte[] recebida = decodificar(partes[2]);
        if (!MessageDigest.isEqual(esperada, recebida)) {
            throw new NaoAutenticadoException("Assinatura do token inválida");
        }

        Map<String, Object> claims = lerJson(partes[1]);

        Object exp = claims.get("exp");
        if (exp instanceof Number numero && Instant.now().getEpochSecond() >= numero.longValue()) {
            throw new NaoAutenticadoException("Token expirado");
        }

        Object sub = claims.get("sub");
        if (sub == null || sub.toString().isBlank()) {
            throw new NaoAutenticadoException("Token sem subject (sub)");
        }
        return new UsuarioToken(sub.toString(), claims);
    }

    private static String algoritmoJava(String alg) {
        return switch (alg) {
            case "HS256" -> "HmacSHA256";
            case "HS384" -> "HmacSHA384";
            case "HS512" -> "HmacSHA512";
            default -> throw new NaoAutenticadoException("Algoritmo de token não suportado: " + alg);
        };
    }

    private byte[] assinar(String algoritmo, String conteudo) {
        try {
            Mac mac = Mac.getInstance(algoritmo);
            mac.init(new SecretKeySpec(chave, algoritmo));
            return mac.doFinal(conteudo.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Falha ao conferir assinatura do JWT", e);
        }
    }

    private Map<String, Object> lerJson(String parteBase64) {
        try {
            return objectMapper.readValue(decodificar(parteBase64), TIPO_MAPA);
        } catch (java.io.IOException e) {
            throw new NaoAutenticadoException("Token JWT malformado");
        }
    }

    private static byte[] decodificar(String parteBase64) {
        try {
            return Base64.getUrlDecoder().decode(parteBase64);
        } catch (IllegalArgumentException e) {
            throw new NaoAutenticadoException("Token JWT malformado");
        }
    }
}
