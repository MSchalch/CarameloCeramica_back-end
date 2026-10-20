package br.com.ceramicacaramelo.backend.dao;

import br.com.ceramicacaramelo.backend.domain.Cupom;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.dto.PageDTO;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class CupomDAO implements IDAO {

    private final EntityManager entityManager;

    public CupomDAO(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void salvar(EntidadeDominio entidade) {
        if (entidade instanceof Cupom) {
            entityManager.persist(entidade);
        }
    }

    @Override
    public void alterar(EntidadeDominio entidade) {
        if (entidade instanceof Cupom) {
            entityManager.merge(entidade);
        }
    }

    @Override
    public void deletar(EntidadeDominio entidade) {
        if (entidade instanceof Cupom) {
            Cupom c = entityManager.find(Cupom.class, entidade.getId());
            if (c != null) {
                entityManager.remove(c);
            }
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<EntidadeDominio> consultar(EntidadeDominio entidade) {
        if (entidade instanceof Cupom cupomFiltro) {
            if (cupomFiltro.getId() != null) {
                Cupom c = entityManager.find(Cupom.class, cupomFiltro.getId());
                return c != null ? (List<EntidadeDominio>) (List<?>) List.of(c) : List.of();
            }

            if (cupomFiltro.getCodigo() != null && !cupomFiltro.getCodigo().trim().isEmpty()) {
                TypedQuery<Cupom> query = entityManager.createQuery(
                    "SELECT c FROM Cupom c WHERE UPPER(c.codigo) = UPPER(:codigo)", Cupom.class
                );
                query.setParameter("codigo", cupomFiltro.getCodigo().trim());
                return (List<EntidadeDominio>) (List<?>) query.getResultList();
            }

            if (cupomFiltro.getCliente() != null && cupomFiltro.getCliente().getId() != null) {
                TypedQuery<Cupom> query = entityManager.createQuery(
                    "SELECT c FROM Cupom c WHERE c.cliente.id = :cid ORDER BY c.id DESC", Cupom.class
                );
                query.setParameter("cid", cupomFiltro.getCliente().getId());
                return (List<EntidadeDominio>) (List<?>) query.getResultList();
            }
        }

        return (List<EntidadeDominio>) (List<?>) entityManager.createQuery("SELECT c FROM Cupom c ORDER BY c.id DESC", Cupom.class).getResultList();
    }

    @Override
    public PageDTO<EntidadeDominio> consultarPaginado(EntidadeDominio entidade, int page, int size) {
        List<EntidadeDominio> lista = consultar(entidade);
        return new PageDTO<>(lista, lista.size(), size, page);
    }
}
