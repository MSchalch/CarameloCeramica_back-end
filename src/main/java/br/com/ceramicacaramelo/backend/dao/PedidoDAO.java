package br.com.ceramicacaramelo.backend.dao;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.Pedido;
import br.com.ceramicacaramelo.backend.dto.PageDTO;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class PedidoDAO implements IDAO {

    private final EntityManager entityManager;

    public PedidoDAO(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void salvar(EntidadeDominio entidade) {
        if (entidade instanceof Pedido pedido) {
            if (pedido.getItens() != null) {
                pedido.getItens().forEach(i -> i.setPedido(pedido));
            }
            if (pedido.getPagamentos() != null) {
                pedido.getPagamentos().forEach(p -> p.setPedido(pedido));
            }
            entityManager.persist(pedido);
        }
    }

    @Override
    public void alterar(EntidadeDominio entidade) {
        if (entidade instanceof Pedido pedido) {
            if (pedido.getItens() != null) {
                pedido.getItens().forEach(i -> i.setPedido(pedido));
            }
            if (pedido.getPagamentos() != null) {
                pedido.getPagamentos().forEach(p -> p.setPedido(pedido));
            }
            entityManager.merge(pedido);
        }
    }

    @Override
    public void deletar(EntidadeDominio entidade) {
        if (entidade instanceof Pedido) {
            Pedido p = entityManager.find(Pedido.class, entidade.getId());
            if (p != null) {
                entityManager.remove(p);
            }
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<EntidadeDominio> consultar(EntidadeDominio entidade) {
        if (entidade instanceof Pedido pedidoFiltro) {
            if (pedidoFiltro.getId() != null) {
                Pedido p = entityManager.find(Pedido.class, pedidoFiltro.getId());
                return p != null ? (List<EntidadeDominio>) (List<?>) List.of(p) : List.of();
            }

            if (pedidoFiltro.getCliente() != null && pedidoFiltro.getCliente().getId() != null) {
                TypedQuery<Pedido> query = entityManager.createQuery(
                    "SELECT p FROM Pedido p WHERE p.cliente.id = :cid ORDER BY p.id DESC", Pedido.class
                );
                query.setParameter("cid", pedidoFiltro.getCliente().getId());
                return (List<EntidadeDominio>) (List<?>) query.getResultList();
            }

            if (pedidoFiltro.getStatus() != null && !pedidoFiltro.getStatus().trim().isEmpty()) {
                TypedQuery<Pedido> query = entityManager.createQuery(
                    "SELECT p FROM Pedido p WHERE p.status = :st ORDER BY p.id DESC", Pedido.class
                );
                query.setParameter("st", pedidoFiltro.getStatus());
                return (List<EntidadeDominio>) (List<?>) query.getResultList();
            }
        }

        return (List<EntidadeDominio>) (List<?>) entityManager.createQuery("SELECT p FROM Pedido p ORDER BY p.id DESC", Pedido.class).getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public PageDTO<EntidadeDominio> consultarPaginado(EntidadeDominio entidade, int page, int size) {
        List<EntidadeDominio> pedidos = consultar(entidade);
        int total = pedidos.size();
        int from = Math.min(page * size, total);
        int to = Math.min(from + size, total);
        List<EntidadeDominio> sub = pedidos.subList(from, to);
        return new PageDTO<>(sub, total, size, page);
    }
}
