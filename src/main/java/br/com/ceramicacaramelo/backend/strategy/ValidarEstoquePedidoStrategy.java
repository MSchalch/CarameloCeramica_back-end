package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.ItemPedido;
import br.com.ceramicacaramelo.backend.domain.Peca;
import br.com.ceramicacaramelo.backend.domain.Pedido;
import jakarta.persistence.EntityManager;

public class ValidarEstoquePedidoStrategy implements IStrategy {

    private final EntityManager entityManager;

    public ValidarEstoquePedidoStrategy(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Pedido pedido) {
            if (pedido.getItens() == null || pedido.getItens().isEmpty()) {
                return "O pedido deve conter pelo menos um item.";
            }

            for (ItemPedido item : pedido.getItens()) {
                if (item.getPeca() == null || item.getPeca().getId() == null) {
                    return "Item do pedido sem peça associada.";
                }

                Peca pecaNoBanco = entityManager.find(Peca.class, item.getPeca().getId());
                if (pecaNoBanco == null) {
                    return "Peça " + item.getPeca().getId() + " não encontrada.";
                }

                if (!pecaNoBanco.getAtivo()) {
                    return "A peça '" + pecaNoBanco.getNome() + "' está inativa no catálogo.";
                }

                if (pecaNoBanco.getEstoque() < item.getQuantidade()) {
                    return "Estoque insuficiente para a peça '" + pecaNoBanco.getNome() +
                           "'. Disponível: " + pecaNoBanco.getEstoque() +
                           ", Solicitado: " + item.getQuantidade();
                }
            }
        }
        return null;
    }
}
