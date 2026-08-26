package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;

public interface IStrategy {
    public String processar(EntidadeDominio entidade);
}
