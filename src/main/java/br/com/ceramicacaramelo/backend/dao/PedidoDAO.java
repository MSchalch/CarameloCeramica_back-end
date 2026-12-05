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
            if (pedido.getCliente() != null && pedido.getCliente().getId() != null) {
                pedido.setCliente(entityManager.find(br.com.ceramicacaramelo.backend.domain.Cliente.class, pedido.getCliente().getId()));
            }
            if (pedido.getCupomPromocional() != null && pedido.getCupomPromocional().getId() != null) {
                pedido.setCupomPromocional(entityManager.find(br.com.ceramicacaramelo.backend.domain.Cupom.class, pedido.getCupomPromocional().getId()));
            }
            if (pedido.getItens() != null) {
                for (var i : pedido.getItens()) {
                    i.setPedido(pedido);
                    if (i.getQuantidadeTroca() == null) {
                        i.setQuantidadeTroca(0);
                    }
                    if (i.getPeca() != null && i.getPeca().getId() != null) {
                        i.setPeca(entityManager.find(br.com.ceramicacaramelo.backend.domain.Peca.class, i.getPeca().getId()));
                    }
                }
            }
            if (pedido.getPagamentos() != null) {
                for (br.com.ceramicacaramelo.backend.domain.PagamentoPedido p : pedido.getPagamentos()) {
                    p.setPedido(pedido);
                    if (p.getCupomTroca() != null && p.getCupomTroca().getId() != null) {
                        p.setCupomTroca(entityManager.find(br.com.ceramicacaramelo.backend.domain.Cupom.class, p.getCupomTroca().getId()));
                    }
                    if (p.getCartao() != null) {
                        if (p.getCartao().getId() == null) {
                            if (p.getCartao().getCliente() == null && pedido.getCliente() != null) {
                                p.getCartao().setCliente(pedido.getCliente());
                            }
                            entityManager.persist(p.getCartao());
                        } else {
                            p.setCartao(entityManager.find(br.com.ceramicacaramelo.backend.domain.CartaoCredito.class, p.getCartao().getId()));
                        }
                    }
                }
            }
            entityManager.persist(pedido);
        }
    }

    @Override
    public void alterar(EntidadeDominio entidade) {
        if (entidade instanceof Pedido pedido) {
            if (pedido.getItens() != null) {
                pedido.getItens().forEach(i -> {
                    i.setPedido(pedido);
                    if (i.getQuantidadeTroca() == null) {
                        i.setQuantidadeTroca(0);
                    }
                });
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
        if (entidade instanceof Pedido pedidoFiltro) {
            if (pedidoFiltro.getId() != null) {
                Pedido p = entityManager.find(Pedido.class, pedidoFiltro.getId());
                List<EntidadeDominio> list = p != null ? (List<EntidadeDominio>) (List<?>) List.of(p) : List.of();
                return new PageDTO<>(list, list.size(), size, page);
            }

            if (pedidoFiltro.getCliente() != null && pedidoFiltro.getCliente().getId() != null) {
                Long cid = pedidoFiltro.getCliente().getId();
                long total = entityManager.createQuery(
                        "SELECT COUNT(p) FROM Pedido p WHERE p.cliente.id = :cid", Long.class)
                        .setParameter("cid", cid).getSingleResult();
                List<Pedido> sub = entityManager.createQuery(
                        "SELECT p FROM Pedido p WHERE p.cliente.id = :cid ORDER BY p.id DESC", Pedido.class)
                        .setParameter("cid", cid)
                        .setFirstResult(page * size)
                        .setMaxResults(size)
                        .getResultList();
                return new PageDTO<>((List<EntidadeDominio>) (List<?>) sub, total, size, page);
            }

            if (pedidoFiltro.getStatus() != null && !pedidoFiltro.getStatus().trim().isEmpty()) {
                String st = pedidoFiltro.getStatus();
                long total = entityManager.createQuery(
                        "SELECT COUNT(p) FROM Pedido p WHERE p.status = :st", Long.class)
                        .setParameter("st", st).getSingleResult();
                List<Pedido> sub = entityManager.createQuery(
                        "SELECT p FROM Pedido p WHERE p.status = :st ORDER BY p.id DESC", Pedido.class)
                        .setParameter("st", st)
                        .setFirstResult(page * size)
                        .setMaxResults(size)
                        .getResultList();
                return new PageDTO<>((List<EntidadeDominio>) (List<?>) sub, total, size, page);
            }
        }

        long total = entityManager.createQuery("SELECT COUNT(p) FROM Pedido p", Long.class).getSingleResult();
        List<Pedido> sub = entityManager.createQuery("SELECT p FROM Pedido p ORDER BY p.id DESC", Pedido.class)
                .setFirstResult(page * size)
                .setMaxResults(size)
                .getResultList();
        return new PageDTO<>((List<EntidadeDominio>) (List<?>) sub, total, size, page);
    }
}
