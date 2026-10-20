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
                            int novoEstoque = peca.getEstoque() - item.getQuantidade();
                            peca.setEstoque(Math.max(0, novoEstoque));
                            entityManager.merge(peca);
                        }
                    }
                }
            }
        }
        return null;
    }
}
