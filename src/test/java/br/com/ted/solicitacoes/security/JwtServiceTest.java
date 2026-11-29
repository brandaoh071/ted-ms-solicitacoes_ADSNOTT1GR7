package br.com.ted.solicitacoes.security;

import br.com.ted.solicitacoes.exception.NaoAutenticadoException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SEGREDO = "segredo-de-teste-compartilhado-entre-os-servicos";

    private final JwtService jwt = new JwtService(new ObjectMapper(), SEGREDO, false);

    @Test
    void leOSubjectDeUmTokenValido() throws Exception {
        long exp = Instant.now().plusSeconds(3600).getEpochSecond();
        String token = gerar(SEGREDO, "{\"sub\":\"aluno@ies.br\",\"role\":\"DISCENTE\",\"exp\":" + exp + "}");

        UsuarioToken u = jwt.usuarioObrigatorio("Bearer " + token);

        assertThat(u.login()).isEqualTo("aluno@ies.br");
        assertThat(u.claims()).containsEntry("role", "DISCENTE");
    }

    @Test
    void recusaTokenAssinadoComOutroSegredo() throws Exception {
        String token = gerar("outro-segredo-qualquer", "{\"sub\":\"aluno@ies.br\"}");

        assertThatThrownBy(() -> jwt.usuarioObrigatorio("Bearer " + token))
                .isInstanceOf(NaoAutenticadoException.class);
    }

    @Test
    void recusaTokenExpirado() throws Exception {
        long exp = Instant.now().minusSeconds(60).getEpochSecond();
        String token = gerar(SEGREDO, "{\"sub\":\"aluno@ies.br\",\"exp\":" + exp + "}");

        assertThatThrownBy(() -> jwt.usuarioObrigatorio("Bearer " + token))
                .isInstanceOf(NaoAutenticadoException.class);
    }

    @Test
    void semHeaderNaoHaUsuario() {
        assertThat(jwt.usuarioDoHeader(null)).isEmpty();
        assertThatThrownBy(() -> jwt.usuarioObrigatorio(null)).isInstanceOf(NaoAutenticadoException.class);
    }

    private static String gerar(String segredo, String payloadJson) throws Exception {
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String header = b64.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = b64.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(segredo.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String assinatura = b64.encodeToString(
                mac.doFinal((header + "." + payload).getBytes(StandardCharsets.US_ASCII)));
        return header + "." + payload + "." + assinatura;
    }
}
