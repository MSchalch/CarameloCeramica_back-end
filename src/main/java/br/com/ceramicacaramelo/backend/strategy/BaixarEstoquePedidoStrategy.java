package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.ItemPedido;
import br.com.ceramicacaramelo.backend.domain.Peca;
import br.com.ceramicacaramelo.backend.domain.Pedido;
import jakarta.persistence.EntityManager;

public class BaixarEstoquePedidoStrategy implements IStrategy {

    private final EntityManager entityManager;

    public BaixarEstoquePedidoStrategy(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Pedido pedido) {
            // RF0053, RN0028: Dar baixa no estoque somente nas compras aprovadas, com status diferente de EM PROCESSAMENTO
            if (!"APROVADA".equalsIgnoreCase(pedido.getStatus())) {
                return null;
            }
            if (pedido.getItens() != null) {
                for (ItemPedido item : pedido.getItens()) {
                    if (item.getPeca() != null && item.getPeca().getId() != null) {
                        Peca peca = entityManager.find(Peca.class, item.getPeca().getId());
                        if (peca != null) {
                            int novoEstoque = Math.max(0, peca.getEstoque() - item.getQuantidade());
                            peca.setEstoque(novoEstoque);
                            // RF0013 e RN0016: Inativar peça automaticamente ao zerar estoque, categorizando como FORA DE MERCADO
                            if (novoEstoque == 0) {
                                peca.setAtivo(false);
                                peca.setCategoriaInativacao("FORA DE MERCADO");
                                peca.setMotivoInativacao("Peça sem estoque inativada automaticamente (RF0013 / RN0016)");
                            }
                            entityManager.merge(peca);
                        }
                    }
                }
            }
        }
        return null;
    }
}
