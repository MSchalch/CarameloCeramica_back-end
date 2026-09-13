package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.Peca;

import java.util.UUID;

public class GerarSkuPecaStrategy implements IStrategy {
    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Peca peca) {
            if (peca.getSku() == null || peca.getSku().trim().isEmpty()) {
                String prefixo = "CER";
                if (peca.getCategoria() != null && peca.getCategoria().length() >= 3) {
                    prefixo = peca.getCategoria().substring(0, 3).toUpperCase();
                }
                String codigo = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
                peca.setSku(prefixo + "-" + codigo);
            }
        }
        return null;
    }
}
