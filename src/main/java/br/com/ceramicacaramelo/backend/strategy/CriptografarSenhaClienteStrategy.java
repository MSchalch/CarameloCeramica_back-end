package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;

public class CriptografarSenhaClienteStrategy implements IStrategy {

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente cliente) {
            // Diretiva do projeto: não utilizar mecanismo de criptografia de senha por enquanto.
            // A senha permanece em texto puro para validação direta e simplificada.
            if (cliente.getSenha() != null) {
                cliente.setSenha(cliente.getSenha().trim());
            }
        }
        return null;
    }
}
