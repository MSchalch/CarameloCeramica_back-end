package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.Cupom;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.ItemPedido;
import br.com.ceramicacaramelo.backend.domain.Peca;
import br.com.ceramicacaramelo.backend.domain.Pedido;
import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class ProcessarTrocaPedidoStrategy implements IStrategy {

    private final EntityManager entityManager;

    public ProcessarTrocaPedidoStrategy(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    private String normalizarStatus(String st) {
        if (st == null) return "";
        String upper = st.trim().toUpperCase();
        return switch (upper) {
            case "PAGAMENTO REALIZADO", "PAGAMENTO APROVADO" -> "APROVADA";
            case "EM TRÂNSITO", "EM TRANSITO" -> "EM TRANSPORTE";
            case "TROCA SOLICITADA" -> "EM TROCA";
            case "TROCA ACEITA" -> "TROCA AUTORIZADA";
            case "TROCA PROCESSADA", "ITEM RECEBIDO" -> "TROCADO";
            default -> upper;
        };
    }

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Pedido pedido && pedido.getId() != null) {
            Pedido pedidoBanco = entityManager.find(Pedido.class, pedido.getId());
            if (pedidoBanco == null) {
                return "Pedido não encontrado.";
            }

            String statusAntigo = normalizarStatus(pedidoBanco.getStatus());
            String novoStatus = normalizarStatus(pedido.getStatus());
            pedido.setStatus(novoStatus);

            // Mapear quantidades de troca já salvas no banco por ID do item ou ID da peça
            Map<Long, Integer> mapQtdTrocaBancoPorPeca = new HashMap<>();
            if (pedidoBanco.getItens() != null) {
                for (ItemPedido ib : pedidoBanco.getItens()) {
                    if (ib.getPeca() != null && ib.getPeca().getId() != null) {
                        int q = ib.getQuantidadeTroca() != null ? ib.getQuantidadeTroca() : 0;
                        mapQtdTrocaBancoPorPeca.merge(ib.getPeca().getId(), q, Integer::sum);
                    }
                }
            }

            // Garantir que quantidadeTroca nunca seja null nos itens recebidos
            if (pedido.getItens() != null) {
                for (ItemPedido item : pedido.getItens()) {
                    if (item.getQuantidadeTroca() == null) {
                        Long pecaId = item.getPeca() != null ? item.getPeca().getId() : null;
                        item.setQuantidadeTroca(pecaId != null ? mapQtdTrocaBancoPorPeca.getOrDefault(pecaId, 0) : 0);
                    }
                }
            }

            // 1. Validação de Despacho: APROVADA -> EM TRANSPORTE (RF0038, RN0039)
            if ("EM TRANSPORTE".equals(novoStatus) && !statusAntigo.equals("EM TRANSPORTE")) {
                if (!statusAntigo.equals("APROVADA") && !statusAntigo.equals("EM PROCESSAMENTO")) {
                    return "Regra RN0039: Apenas vendas com status APROVADA podem ser despachadas para EM TRANSPORTE (status atual: " + statusAntigo + ").";
                }
            }

            // 2. Validação de Entrega: EM TRANSPORTE -> ENTREGUE (RF0039, RN0040)
            if ("ENTREGUE".equals(novoStatus) && !statusAntigo.equals("ENTREGUE")) {
                if (!statusAntigo.equals("EM TRANSPORTE") && !statusAntigo.equals("APROVADA")) {
                    return "Regra RN0040: Apenas pedidos EM TRANSPORTE podem ter a entrega confirmada para ENTREGUE (status atual: " + statusAntigo + ").";
                }
            }

            // 3. Solicitação de Troca: ENTREGUE -> EM TROCA (RF0040, RN0041, RN0043)
            if ("EM TROCA".equals(novoStatus)) {
                if (!statusAntigo.equals("ENTREGUE") && !statusAntigo.equals("EM TROCA")) {
                    return "Regra RN0043: A troca só pode ser solicitada para pedidos com status ENTREGUE (status atual: " + statusAntigo + ").";
                }

                if (pedido.getItens() != null && !pedido.getItens().isEmpty()) {
                    boolean temAlgumItemSelecionado = pedido.getItens().stream()
                            .anyMatch(i -> i.getQuantidadeTroca() != null && i.getQuantidadeTroca() > 0);

                    for (ItemPedido item : pedido.getItens()) {
                        if (!temAlgumItemSelecionado) {
                            // Troca da compra inteira (todos os itens)
                            item.setQuantidadeTroca(item.getQuantidade());
                        } else {
                            int qTroca = item.getQuantidadeTroca() != null ? item.getQuantidadeTroca() : 0;
                            if (qTroca < 0 || qTroca > item.getQuantidade()) {
                                return "Regra RN0041: Quantidade solicitada para troca inválida no item.";
                            }
                            item.setQuantidadeTroca(qTroca);
                        }
                    }
                }
            }

            // 4. Autorização da Troca: EM TROCA -> TROCA AUTORIZADA (RF0041, RNF0046)
            if ("TROCA AUTORIZADA".equals(novoStatus) && !statusAntigo.equals("TROCA AUTORIZADA")) {
                if (!statusAntigo.equals("EM TROCA")) {
                    return "Regra RF0041: Apenas pedidos com status EM TROCA podem receber autorização de troca (status atual: " + statusAntigo + ").";
                }
                // Preservar quantidades de troca já registradas (mantendo 0 nos itens não selecionados em troca parcial)
                boolean algumSalvoNoBanco = mapQtdTrocaBancoPorPeca.values().stream().anyMatch(q -> q > 0);
                if (pedido.getItens() != null) {
                    for (ItemPedido item : pedido.getItens()) {
                        if (item.getQuantidadeTroca() == null || item.getQuantidadeTroca() == 0) {
                            Long pecaId = item.getPeca() != null ? item.getPeca().getId() : null;
                            int salvo = pecaId != null ? mapQtdTrocaBancoPorPeca.getOrDefault(pecaId, 0) : 0;
                            item.setQuantidadeTroca(algumSalvoNoBanco ? salvo : item.getQuantidade());
                        }
                    }
                }
            }

            // 4b. Recusa / Negação da Troca: EM TROCA -> TROCA RECUSADA
            if ("TROCA RECUSADA".equals(novoStatus) && !statusAntigo.equals("TROCA RECUSADA")) {
                if (!statusAntigo.equals("EM TROCA")) {
                    return "Apenas pedidos com status EM TROCA podem ter a solicitação de troca negada (status atual: " + statusAntigo + ").";
                }
                if (pedido.getItens() != null) {
                    for (ItemPedido item : pedido.getItens()) {
                        item.setQuantidadeTroca(0);
                    }
                }
            }

            // 5. Confirmação do Recebimento da Troca: TROCA AUTORIZADA -> TROCADO (RF0043, RN0042, RF0044, RF0045, RF0054)
            if ("TROCADO".equals(novoStatus) && !statusAntigo.equals("TROCADO")) {
                if (!statusAntigo.equals("TROCA AUTORIZADA") && !statusAntigo.equals("EM TROCA")) {
                    return "Regra RN0042: O recebimento da troca só pode ser confirmado para pedidos com status TROCA AUTORIZADA (status atual: " + statusAntigo + ").";
                }

                // RF0044: Administrador define se as peças devolvidas retornam ao estoque (padrão: true)
                boolean deveRetornarEstoque = pedido.getRetornarAoEstoque() == null || Boolean.TRUE.equals(pedido.getRetornarAoEstoque());

                BigDecimal valorTroca = BigDecimal.ZERO;
                var itensReferencia = (pedido.getItens() != null && !pedido.getItens().isEmpty())
                        ? pedido.getItens()
                        : pedidoBanco.getItens();

                boolean algumComQtdTroca = itensReferencia.stream()
                        .anyMatch(i -> (i.getQuantidadeTroca() != null && i.getQuantidadeTroca() > 0) ||
                                       (i.getPeca() != null && mapQtdTrocaBancoPorPeca.getOrDefault(i.getPeca().getId(), 0) > 0));

                for (ItemPedido item : itensReferencia) {
                    Long pecaId = item.getPeca() != null ? item.getPeca().getId() : null;
                    int qtdTrocada = item.getQuantidadeTroca() != null ? item.getQuantidadeTroca() : 0;
                    if (qtdTrocada == 0 && pecaId != null) {
                        qtdTrocada = mapQtdTrocaBancoPorPeca.getOrDefault(pecaId, 0);
                    }
                    if (!algumComQtdTroca) {
                        qtdTrocada = item.getQuantidade();
                    }
                    item.setQuantidadeTroca(qtdTrocada);

                    if (qtdTrocada > 0) {
                        BigDecimal unitario = item.getValorUnitario() != null ? item.getValorUnitario() : BigDecimal.ZERO;
                        valorTroca = valorTroca.add(unitario.multiply(BigDecimal.valueOf(qtdTrocada)));

                        // RF0044 e RF0054: Realizar a reentrada dos itens trocados no estoque quando definido pelo administrador
                        if (deveRetornarEstoque && pecaId != null) {
                            Peca pecaNoBanco = entityManager.find(Peca.class, pecaId);
                            if (pecaNoBanco != null) {
                                int novoEst = (pecaNoBanco.getEstoque() != null ? pecaNoBanco.getEstoque() : 0) + qtdTrocada;
                                pecaNoBanco.setEstoque(novoEst);
                                if (novoEst > 0 && Boolean.FALSE.equals(pecaNoBanco.getAtivo()) && "FORA DE MERCADO".equalsIgnoreCase(pecaNoBanco.getCategoriaInativacao())) {
                                    pecaNoBanco.setAtivo(true);
                                    pecaNoBanco.setMotivoAtivacao("Reentrada em estoque por troca (RF0054)");
                                    pecaNoBanco.setCategoriaAtivacao("REENTRADA_TROCA");
                                }
                                entityManager.merge(pecaNoBanco);
                            }
                        }
                    }
                }

                if (valorTroca.compareTo(BigDecimal.ZERO) <= 0) {
                    valorTroca = pedidoBanco.getValorSubtotal() != null ? pedidoBanco.getValorSubtotal() : pedidoBanco.getValorTotal();
                }

                // RF0044: Gerar cupom de troca ao confirmar o recebimento dos itens e disponibilizá-lo ao cliente
                if (valorTroca != null && valorTroca.compareTo(BigDecimal.ZERO) > 0) {
                    Cupom cupomTroca = new Cupom();
                    cupomTroca.setDataCadastro(LocalDateTime.now());
                    cupomTroca.setCodigo("TROCA-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
                    cupomTroca.setTipo(Cupom.TipoCupom.TROCA);
                    cupomTroca.setValor(valorTroca);
                    cupomTroca.setAtivo(true);
                    cupomTroca.setDataValidade(LocalDate.now().plusMonths(6));
                    cupomTroca.setCliente(pedidoBanco.getCliente());

                    entityManager.persist(cupomTroca);
                }
            }
        }
        return null;
    }
}
