package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.Peca;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class CalcularPrecoVendaPecaStrategy implements IStrategy {
    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Peca peca) {
            BigDecimal margem = peca.getMargemLucro();
            if (peca.getGrupoPrecificacao() != null) {
                String grupo = peca.getGrupoPrecificacao().trim().toUpperCase();
                if (grupo.contains("BASICO") || grupo.contains("BÁSICO")) {
                    margem = new BigDecimal("30.00");
                } else if (grupo.contains("PREMIUM")) {
                    margem = new BigDecimal("50.00");
                } else if (grupo.contains("LUXO")) {
                    margem = new BigDecimal("100.00");
                }
            }
            peca.setMargemLucro(margem);

            if (peca.getCusto() != null && peca.getCusto().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal fator = BigDecimal.ONE.add(margem.divide(new BigDecimal("100.00"), 4, RoundingMode.HALF_UP));
                BigDecimal precoCalculado = peca.getCusto().multiply(fator).setScale(2, RoundingMode.HALF_UP);
                if (peca.getValorVenda() == null || peca.getValorVenda().compareTo(BigDecimal.ZERO) <= 0) {
                    peca.setValorVenda(precoCalculado);
                }
            } else if (peca.getValorVenda() == null || peca.getValorVenda().compareTo(BigDecimal.ZERO) <= 0) {
                peca.setValorVenda(new BigDecimal("49.90")); // Valor base padrão
            }

            if (peca.getEstoque() == null) {
                peca.setEstoque(0);
            }

            if (peca.getAtivo() == null) {
                peca.setAtivo(true);
            }
        }
        return null;
    }
}
