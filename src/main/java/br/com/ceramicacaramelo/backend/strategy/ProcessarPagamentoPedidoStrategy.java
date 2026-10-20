package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.Cupom;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.PagamentoPedido;
import br.com.ceramicacaramelo.backend.domain.Pedido;
import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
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
                pedido.setDataPedido(LocalDateTime.now());
            }

            // Validar cupom promocional (RN0033: apenas um cupom promocional por compra)
            BigDecimal descontoPromocional = BigDecimal.ZERO;
            if (pedido.getCupomPromocional() != null && pedido.getCupomPromocional().getCodigo() != null && !pedido.getCupomPromocional().getCodigo().trim().isEmpty()) {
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
                descontoPromocional = cupomBanco.getValor();
            }
            pedido.setValorDesconto(descontoPromocional);

            // Total do pedido = (Subtotal - Desconto + Frete)
            BigDecimal subtotal = pedido.getValorSubtotal() != null ? pedido.getValorSubtotal() : BigDecimal.ZERO;
            BigDecimal frete = pedido.getValorFrete() != null ? pedido.getValorFrete() : BigDecimal.ZERO;
            BigDecimal totalCalculado = subtotal.subtract(descontoPromocional).add(frete);
            if (totalCalculado.compareTo(BigDecimal.ZERO) < 0) {
                totalCalculado = BigDecimal.ZERO;
            }
            pedido.setValorTotal(totalCalculado);

            // RF0037: Ao finalizar a compra, definir inicialmente o status EM PROCESSAMENTO
            boolean simulouRecusa = "REPROVADA".equalsIgnoreCase(pedido.getStatus());
            pedido.setStatus("EM PROCESSAMENTO");

            if (totalCalculado.compareTo(BigDecimal.ZERO) == 0) {
                pedido.setStatus(simulouRecusa ? "REPROVADA" : "APROVADA");
                return null;
            }

            if (pedido.getPagamentos() == null || pedido.getPagamentos().isEmpty()) {
                return "Nenhuma forma de pagamento informada para o valor total de R$ " + totalCalculado;
            }

            // Separar pagamentos de cartão e cupons de troca
            List<PagamentoPedido> pagamentosCartao = new ArrayList<>();
            List<PagamentoPedido> pagamentosCupomTroca = new ArrayList<>();
            java.util.Set<String> bandeirasPermitidas = java.util.Set.of("VISA", "MASTERCARD", "ELO", "AMEX", "HIPERCARD");

            for (PagamentoPedido pag : pedido.getPagamentos()) {
                if ("CUPOM_TROCA".equalsIgnoreCase(pag.getFormaPagamento())) {
                    pagamentosCupomTroca.add(pag);
                } else if ("CARTAO".equalsIgnoreCase(pag.getFormaPagamento())) {
                    pagamentosCartao.add(pag);
                    if (pag.getCartao() != null) {
                        if (pag.getCartao().getBandeira() != null && !pag.getCartao().getBandeira().trim().isEmpty()) {
                            if (!bandeirasPermitidas.contains(pag.getCartao().getBandeira().trim().toUpperCase())) {
                                return "Regra RN0025: Bandeira de cartão não permitida (" + pag.getCartao().getBandeira() + ").";
                            }
                        }
                        if (pag.getCartao().getNumero() != null) {
                            String numLimpo = pag.getCartao().getNumero().replaceAll("\\D", "");
                            if (numLimpo.endsWith("0000")) {
                                simulouRecusa = true;
                            }
                        }
                    }
                } else {
                    return "Forma de pagamento não suportada: " + pag.getFormaPagamento();
                }
            }

            // Processar cupons de troca (RN0035 e RN0036)
            BigDecimal valorPendente = totalCalculado;
            BigDecimal somaCuponsTroca = BigDecimal.ZERO;
            List<Cupom> cuponsParaInativar = new ArrayList<>();

            for (PagamentoPedido pagTroca : pagamentosCupomTroca) {
                if (pagTroca.getCupomTroca() == null || pagTroca.getCupomTroca().getCodigo() == null) {
                    return "Cupom de troca não informado corretamente.";
                }
                String codTroca = pagTroca.getCupomTroca().getCodigo().trim();

                // RN0036: Não permitir uso de cupons desnecessários
                if (valorPendente.compareTo(BigDecimal.ZERO) <= 0) {
                    return "Regra RN0036: Cupom de troca '" + codTroca + "' é desnecessário. O valor da compra já foi coberto.";
                }

                Cupom cupomTrocaBanco = entityManager.createQuery(
                    "SELECT c FROM Cupom c WHERE UPPER(c.codigo) = UPPER(:cod) AND c.ativo = TRUE", Cupom.class
                ).setParameter("cod", codTroca).getResultStream().findFirst().orElse(null);

                if (cupomTrocaBanco == null) {
                    return "Cupom de troca '" + codTroca + "' inválido ou já utilizado.";
                }
                if (cupomTrocaBanco.getTipo() != Cupom.TipoCupom.TROCA) {
                    return "O cupom '" + codTroca + "' não é um cupom de troca.";
                }

                pagTroca.setCupomTroca(cupomTrocaBanco);
                // RN0035: considerar sempre o valor máximo dos cupons
                BigDecimal valCupom = cupomTrocaBanco.getValor();
                pagTroca.setValorPago(valCupom);

                somaCuponsTroca = somaCuponsTroca.add(valCupom);
                valorPendente = valorPendente.subtract(valCupom);
                cuponsParaInativar.add(cupomTrocaBanco);
            }

            // Saldo restante após cupons de troca
            BigDecimal saldoRestante = totalCalculado.subtract(somaCuponsTroca);
            if (saldoRestante.compareTo(BigDecimal.ZERO) < 0) {
                saldoRestante = BigDecimal.ZERO;
            }

            // Se ainda restar saldo a pagar, obriga cartão
            if (saldoRestante.compareTo(BigDecimal.ZERO) > 0) {
                if (pagamentosCartao.isEmpty()) {
                    return "Saldo restante de R$ " + saldoRestante + " deve ser coberto com cartão de crédito.";
                }

                BigDecimal somaCartoes = BigDecimal.ZERO;
                for (PagamentoPedido pagCartao : pagamentosCartao) {
                    if (pagCartao.getValorPago() == null || pagCartao.getValorPago().compareTo(BigDecimal.ZERO) <= 0) {
                        return "Valor inválido no cartão de crédito.";
                    }
                    somaCartoes = somaCartoes.add(pagCartao.getValorPago());
                }

                if (somaCartoes.compareTo(saldoRestante) < 0) {
                    return "O valor pago em cartões (R$ " + somaCartoes + ") é insuficiente para o saldo restante de R$ " + saldoRestante + ".";
                }

                // Validação de valor mínimo dos cartões (RN0034 e RN0035):
                boolean usouCupons = !pagamentosCupomTroca.isEmpty() || descontoPromocional.compareTo(BigDecimal.ZERO) > 0;

                if (!usouCupons) {
                    // Sem cupons: se houver mais de um cartão, cada um deve ser >= R$ 10,00 (RN0034)
                    if (pagamentosCartao.size() > 1) {
                        for (PagamentoPedido pagCartao : pagamentosCartao) {
                            if (pagCartao.getValorPago().compareTo(new BigDecimal("10.00")) < 0) {
                                return "Regra RN0034: Pagamento com mais de um cartão de crédito exige valor mínimo de R$ 10,00 por cartão.";
                            }
                        }
                    }
                } else {
                    // Com cupons (RN0035): apenas se for cobrir o saldo residual de cupons é permitido valor < R$ 10,00
                    if (pagamentosCartao.size() > 1) {
                        for (PagamentoPedido pagCartao : pagamentosCartao) {
                            if (pagCartao.getValorPago().compareTo(new BigDecimal("10.00")) < 0 && pagCartao.getValorPago().compareTo(saldoRestante) != 0) {
                                return "Regra RN0034/RN0035: Pagamento com múltiplos cartões exige valor mínimo de R$ 10,00 por cartão, exceto para o resíduo exato.";
                            }
                        }
                    }
                }
            }

            // RN0037 e RN0038: Validar pagamento com operadora simulada e definir APROVADA ou REPROVADA
            if (simulouRecusa) {
                pedido.setStatus("REPROVADA");
                return null;
            }

            // Se aprovado e valor dos cupons superar o total: RN0036 geração de cupom de troca para a diferença
            if (somaCuponsTroca.compareTo(totalCalculado) > 0) {
                BigDecimal trocoDiferenca = somaCuponsTroca.subtract(totalCalculado);
                Cupom novoCupomTroco = new Cupom();
                novoCupomTroco.setCodigo("TROCA-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
                novoCupomTroco.setTipo(Cupom.TipoCupom.TROCA);
                novoCupomTroco.setValor(trocoDiferenca);
                novoCupomTroco.setAtivo(true);
                novoCupomTroco.setDataValidade(LocalDate.now().plusYears(1));
                novoCupomTroco.setDataCadastro(LocalDateTime.now());
                if (pedido.getCliente() != null && pedido.getCliente().getId() != null) {
                    novoCupomTroco.setCliente(pedido.getCliente());
                }
                entityManager.persist(novoCupomTroco);
            }

            // Inativar cupons de troca usados apenas quando a compra é aprovada
            for (Cupom c : cuponsParaInativar) {
                c.setAtivo(false);
                entityManager.merge(c);
            }

            // RN0038: Sistema define APROVADA após validar o pagamento
            pedido.setStatus("APROVADA");

            // RN0027: Cliente recebe ranking numérico com base no volume de compras aprovadas
            if (pedido.getCliente() != null && pedido.getCliente().getId() != null) {
                br.com.ceramicacaramelo.backend.domain.Cliente clienteBanco = entityManager.find(
                        br.com.ceramicacaramelo.backend.domain.Cliente.class,
                        pedido.getCliente().getId()
                );
                if (clienteBanco != null) {
                    int rankingAtual = clienteBanco.getRanking() != null ? clienteBanco.getRanking() : 0;
                    int pontosCompra = Math.max(1, totalCalculado.divide(new BigDecimal("50.00"), 0, java.math.RoundingMode.CEILING).intValue());
                    clienteBanco.setRanking(rankingAtual + pontosCompra);
                    entityManager.merge(clienteBanco);
                }
            }
        }
        return null;
    }
}
