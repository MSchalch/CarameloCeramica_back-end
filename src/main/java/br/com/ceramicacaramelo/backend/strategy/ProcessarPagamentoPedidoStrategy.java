package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.Cupom;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.PagamentoPedido;
import br.com.ceramicacaramelo.backend.domain.Pedido;
import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import java.util.UUID;

public class ProcessarPagamentoPedidoStrategy implements IStrategy {

    private final EntityManager entityManager;

    public ProcessarPagamentoPedidoStrategy(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Pedido pedido) {
            // Gerar código único do pedido
            if (pedido.getCodigoPedido() == null || pedido.getCodigoPedido().trim().isEmpty()) {
                pedido.setCodigoPedido("PED-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            }

            if (pedido.getDataPedido() == null) {
                pedido.setDataPedido(java.time.LocalDateTime.now());
            }

            // Validar cupom promocional se informado (apenas 1 por compra - RN0035)
            if (pedido.getCupomPromocional() != null && pedido.getCupomPromocional().getCodigo() != null) {
                String cod = pedido.getCupomPromocional().getCodigo().trim();
                Cupom cupomBanco = entityManager.createQuery(
                    "SELECT c FROM Cupom c WHERE UPPER(c.codigo) = UPPER(:cod) AND c.ativo = TRUE", Cupom.class
                ).setParameter("cod", cod).getResultStream().findFirst().orElse(null);

                if (cupomBanco == null) {
                    return "Cupom promocional '" + cod + "' inválido ou inativo.";
                }

                if (cupomBanco.getTipo() != Cupom.TipoCupom.PROMOCIONAL) {
                    return "O cupom '" + cod + "' não é um cupom promocional.";
                }

                pedido.setCupomPromocional(cupomBanco);
                pedido.setValorDesconto(cupomBanco.getValor());
            }

            // Calcular total: (Subtotal - Desconto + Frete)
            BigDecimal subtotal = pedido.getValorSubtotal() != null ? pedido.getValorSubtotal() : BigDecimal.ZERO;
            BigDecimal frete = pedido.getValorFrete() != null ? pedido.getValorFrete() : BigDecimal.ZERO;
            BigDecimal desconto = pedido.getValorDesconto() != null ? pedido.getValorDesconto() : BigDecimal.ZERO;

            BigDecimal totalCalculado = subtotal.subtract(desconto).add(frete);
            if (totalCalculado.compareTo(BigDecimal.ZERO) < 0) {
                totalCalculado = BigDecimal.ZERO;
            }
            pedido.setValorTotal(totalCalculado);

            // Validar somatório dos pagamentos
            if (totalCalculado.compareTo(BigDecimal.ZERO) > 0) {
                if (pedido.getPagamentos() == null || pedido.getPagamentos().isEmpty()) {
                    return "Nenhuma forma de pagamento informada para o valor total de R$ " + totalCalculado;
                }

                BigDecimal somaPagamentos = BigDecimal.ZERO;
                for (PagamentoPedido pag : pedido.getPagamentos()) {
                    if (pag.getValorPago() == null || pag.getValorPago().compareTo(BigDecimal.ZERO) <= 0) {
                        return "Valor inválido em uma das formas de pagamento.";
                    }

                    // Se for cartão, regra RN0034: valor mínimo por cartão de R$ 10,00 quando houver múltiplos cartões
                    if ("CARTAO".equalsIgnoreCase(pag.getFormaPagamento())) {
                        if (pedido.getPagamentos().size() > 1 && pag.getValorPago().compareTo(new BigDecimal("10.00")) < 0) {
                            return "Regra RN0034: O valor mínimo por cartão de crédito deve ser de R$ 10,00.";
                        }
                    }

                    // Se for cupom de troca
                    if ("CUPOM_TROCA".equalsIgnoreCase(pag.getFormaPagamento())) {
                        if (pag.getCupomTroca() != null && pag.getCupomTroca().getCodigo() != null) {
                            String codTroca = pag.getCupomTroca().getCodigo().trim();
                            Cupom cupomTroca = entityManager.createQuery(
                                "SELECT c FROM Cupom c WHERE UPPER(c.codigo) = UPPER(:cod) AND c.ativo = TRUE", Cupom.class
                            ).setParameter("cod", codTroca).getResultStream().findFirst().orElse(null);

                            if (cupomTroca == null) {
                                return "Cupom de troca '" + codTroca + "' inválido ou já utilizado.";
                            }
                            pag.setCupomTroca(cupomTroca);
                            // Inativar cupom de troca usado
                            cupomTroca.setAtivo(false);
                            entityManager.merge(cupomTroca);
                        }
                    }

                    somaPagamentos = somaPagamentos.add(pag.getValorPago());
                }

                if (somaPagamentos.compareTo(totalCalculado) < 0) {
                    return "O valor total pago (R$ " + somaPagamentos + ") é menor que o valor do pedido (R$ " + totalCalculado + ").";
                }
            }

            if (pedido.getStatus() == null || pedido.getStatus().trim().isEmpty()) {
                pedido.setStatus("EM PROCESSAMENTO");
            }
        }
        return null;
    }
}
