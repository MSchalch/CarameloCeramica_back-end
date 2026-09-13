package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.Peca;
import jakarta.persistence.EntityManager;

public class ValidarExistenciaPecaStrategy implements IStrategy {

    private final EntityManager entityManager;

    public ValidarExistenciaPecaStrategy(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Peca peca) {
            if (peca.getId() == null) {
                return "ID da peça é obrigatório para esta operação.";
            }
            Peca existente = entityManager.find(Peca.class, peca.getId());
            if (existente == null) {
                return "Peça de cerâmica não encontrada.";
            }

            if (peca.getDataCadastro() == null) {
                peca.setDataCadastro(existente.getDataCadastro());
            }
            if (peca.getSku() == null || peca.getSku().trim().isEmpty()) {
                peca.setSku(existente.getSku());
            }
            if (peca.getImagemUrl() == null && existente.getImagemUrl() != null) {
                peca.setImagemUrl(existente.getImagemUrl());
            }
            if (peca.getEstoque() == null) {
                peca.setEstoque(existente.getEstoque());
            }
            if (peca.getAtivo() == null) {
                peca.setAtivo(existente.getAtivo());
            }
            if (peca.getValorVenda() == null || peca.getValorVenda().doubleValue() <= 0) {
                peca.setValorVenda(existente.getValorVenda());
            }
        }
        return null;
    }
}
