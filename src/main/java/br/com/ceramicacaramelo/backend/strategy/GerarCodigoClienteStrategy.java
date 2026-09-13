package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import java.util.UUID;

public class GerarCodigoClienteStrategy implements IStrategy {
    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente cliente) {
            // RNF0035 Todo cliente recebe um código único.
            if (cliente.getCodigoCliente() == null || cliente.getCodigoCliente().trim().isEmpty()) {
                String codigoUnico = "CLI-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                cliente.setCodigoCliente(codigoUnico);
            }
            if (cliente.getRanking() == null) {
                cliente.setRanking(0);
            }
            if (cliente.getAtivo() == null) {
                cliente.setAtivo(true);
            }
        }
        return null;
    }
}
