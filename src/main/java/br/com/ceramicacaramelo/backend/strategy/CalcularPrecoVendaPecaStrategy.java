package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.Peca;
import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class CalcularPrecoVendaPecaStrategy implements IStrategy {

    private final EntityManager entityManager;

    public CalcularPrecoVendaPecaStrategy() {
        this.entityManager = null;
    }

    public CalcularPrecoVendaPecaStrategy(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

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

            Peca pecaBanco = null;
            if (peca.getId() != null && entityManager != null) {
                pecaBanco = entityManager.find(Peca.class, peca.getId());
            }

            // RF0051 e RN0051: Entrada em estoque e nivelamento pelo maior custo
            boolean isEntradaEstoque = peca.getQuantidadeEntrada() != null && peca.getQuantidadeEntrada() > 0;
            if (isEntradaEstoque && pecaBanco != null) {
                int estoqueAtual = pecaBanco.getEstoque() != null ? pecaBanco.getEstoque() : 0;
                peca.setEstoque(estoqueAtual + peca.getQuantidadeEntrada());

                // RN0051: Se uma mesma peça tiver custos diferentes, o valor de venda deve ser único, nivelado pelo maior custo
                BigDecimal custoAnterior = pecaBanco.getCusto() != null ? pecaBanco.getCusto() : BigDecimal.ZERO;
                BigDecimal novoCusto = peca.getCusto() != null ? peca.getCusto() : BigDecimal.ZERO;
                BigDecimal maiorCusto = novoCusto.max(custoAnterior);
                peca.setCusto(maiorCusto);

                BigDecimal fator = BigDecimal.ONE.add(margem.divide(new BigDecimal("100.00"), 4, RoundingMode.HALF_UP));
                BigDecimal precoNivelado = maiorCusto.multiply(fator).setScale(2, RoundingMode.HALF_UP);
                peca.setValorVenda(precoNivelado);

                // Se estava inativa como FORA DE MERCADO e recebeu estoque, reativa
                if (Boolean.FALSE.equals(pecaBanco.getAtivo()) && "FORA DE MERCADO".equalsIgnoreCase(pecaBanco.getCategoriaInativacao())) {
                    peca.setAtivo(true);
                    peca.setMotivoAtivacao("Reativação automática por entrada de estoque (RF0051)");
                    peca.setCategoriaAtivacao("REPOSICAO_ESTOQUE");
                }
            }

            if (peca.getCusto() != null && peca.getCusto().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal fator = BigDecimal.ONE.add(margem.divide(new BigDecimal("100.00"), 4, RoundingMode.HALF_UP));
                BigDecimal precoMinimoMargem = peca.getCusto().multiply(fator).setScale(2, RoundingMode.HALF_UP);
                if (peca.getValorVenda() == null || peca.getValorVenda().compareTo(BigDecimal.ZERO) <= 0) {
                    peca.setValorVenda(precoMinimoMargem);
                } else if (peca.getValorVenda().compareTo(precoMinimoMargem) < 0) {
                    // RN0014: Alteração de valor abaixo da margem exige autorização de gerente
                    if (!Boolean.TRUE.equals(peca.getAutorizacaoGerente())) {
                        return "Regra RN0014: O valor de venda (R$ " + peca.getValorVenda().setScale(2, RoundingMode.HALF_UP)
                                + ") está abaixo da margem de lucro parametrizada para o grupo " + peca.getGrupoPrecificacao()
                                + " (mínimo R$ " + precoMinimoMargem + "). É necessária autorização de gerente.";
                    }
                }
            } else if (peca.getValorVenda() == null || peca.getValorVenda().compareTo(BigDecimal.ZERO) <= 0) {
                peca.setValorVenda(new BigDecimal("49.90"));
            }

            if (peca.getEstoque() == null) {
                peca.setEstoque(0);
            }

            if (peca.getAtivo() == null) {
                peca.setAtivo(true);
            }

            // RF0013 e RN0016: Peça sem estoque inativada automaticamente é categorizada como FORA DE MERCADO
            if (peca.getEstoque() <= 0 && peca.getId() != null) {
                peca.setAtivo(false);
                peca.setCategoriaInativacao("FORA DE MERCADO");
                if (peca.getMotivoInativacao() == null || peca.getMotivoInativacao().trim().isEmpty()) {
                    peca.setMotivoInativacao("Peça sem estoque inativada automaticamente (RF0013 / RN0016)");
                }
            }
        }
        return null;
    }
}
