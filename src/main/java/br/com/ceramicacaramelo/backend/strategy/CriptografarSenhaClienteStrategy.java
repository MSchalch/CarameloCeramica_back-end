package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

public class CriptografarSenhaClienteStrategy implements IStrategy {

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente cliente) {
            // Regra RNF0033: A senha deve ser criptografada.
            // Se tiver ID e a senha for vazia, significa que ele não quer trocar a senha (RF0028).
            // Se tiver senha, a gente criptografa.
            if (cliente.getSenha() != null && !cliente.getSenha().trim().isEmpty()) {
                // Verifica se já não é um hash do bcrypt para evitar encriptar 2 vezes
                if (!cliente.getSenha().startsWith("$2a$")) {
                    cliente.setSenha(passwordEncoder.encode(cliente.getSenha()));
                }
            }
        }
        return null;
    }
}
