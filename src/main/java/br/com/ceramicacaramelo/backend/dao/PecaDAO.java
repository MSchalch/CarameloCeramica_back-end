package br.com.ceramicacaramelo.backend.dao;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.Peca;
import br.com.ceramicacaramelo.backend.dto.PageDTO;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class PecaDAO implements IDAO {

    private final EntityManager entityManager;

    public PecaDAO(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void salvar(EntidadeDominio entidade) {
        if (entidade instanceof Peca) {
            entityManager.persist(entidade);
        }
    }

    @Override
    public void alterar(EntidadeDominio entidade) {
        if (entidade instanceof Peca) {
            entityManager.merge(entidade);
        }
    }

    @Override
    public void deletar(EntidadeDominio entidade) {
        if (entidade instanceof Peca) {
            Peca peca = entityManager.find(Peca.class, entidade.getId());
            if (peca != null) {
                entityManager.remove(peca);
            }
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<EntidadeDominio> consultar(EntidadeDominio entidade) {
        if (entidade instanceof Peca pecaFiltro) {
            if (pecaFiltro.getId() != null) {
                Peca encontrada = entityManager.find(Peca.class, pecaFiltro.getId());
                if (encontrada != null) {
                    return (List<EntidadeDominio>) (List<?>) List.of(encontrada);
                }
                return List.of();
            }

            StringBuilder jpql = new StringBuilder("SELECT p FROM Peca p WHERE 1=1 ");

            if (pecaFiltro.getNome() != null && !pecaFiltro.getNome().trim().isEmpty()) {
                jpql.append("AND (LOWER(p.nome) LIKE LOWER(CONCAT('%', :termo, '%')) ");
                jpql.append("OR LOWER(p.sku) LIKE LOWER(CONCAT('%', :termo, '%')) ");
                jpql.append("OR LOWER(p.categoria) LIKE LOWER(CONCAT('%', :termo, '%')) ");
                jpql.append("OR LOWER(p.artesaoMarca) LIKE LOWER(CONCAT('%', :termo, '%'))) ");
            }

            if (pecaFiltro.getCategoria() != null && !pecaFiltro.getCategoria().trim().isEmpty()) {
                jpql.append("AND LOWER(p.categoria) = LOWER(:cat) ");
            }

            jpql.append("ORDER BY p.ativo DESC, p.nome ASC");

            TypedQuery<Peca> query = entityManager.createQuery(jpql.toString(), Peca.class);

            if (pecaFiltro.getNome() != null && !pecaFiltro.getNome().trim().isEmpty()) {
                query.setParameter("termo", pecaFiltro.getNome());
            }

            if (pecaFiltro.getCategoria() != null && !pecaFiltro.getCategoria().trim().isEmpty()) {
                query.setParameter("cat", pecaFiltro.getCategoria());
            }

            return (List<EntidadeDominio>) (List<?>) query.getResultList();
        }

        return (List<EntidadeDominio>) (List<?>) entityManager.createQuery("SELECT p FROM Peca p ORDER BY p.ativo DESC, p.nome ASC", Peca.class).getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public PageDTO<EntidadeDominio> consultarPaginado(EntidadeDominio entidade, int page, int size) {
        if (entidade instanceof Peca pecaFiltro) {
            StringBuilder baseJpql = new StringBuilder("FROM Peca p WHERE 1=1 ");

            if (pecaFiltro.getNome() != null && !pecaFiltro.getNome().trim().isEmpty()) {
                baseJpql.append("AND (LOWER(p.nome) LIKE LOWER(CONCAT('%', :termo, '%')) ");
                baseJpql.append("OR LOWER(p.sku) LIKE LOWER(CONCAT('%', :termo, '%')) ");
                baseJpql.append("OR LOWER(p.categoria) LIKE LOWER(CONCAT('%', :termo, '%')) ");
                baseJpql.append("OR LOWER(p.artesaoMarca) LIKE LOWER(CONCAT('%', :termo, '%'))) ");
            }

            if (pecaFiltro.getCategoria() != null && !pecaFiltro.getCategoria().trim().isEmpty()) {
                baseJpql.append("AND LOWER(p.categoria) = LOWER(:cat) ");
            }

            TypedQuery<Long> countQuery = entityManager.createQuery("SELECT COUNT(p) " + baseJpql.toString(), Long.class);
            if (pecaFiltro.getNome() != null && !pecaFiltro.getNome().trim().isEmpty()) {
                countQuery.setParameter("termo", pecaFiltro.getNome());
            }
            if (pecaFiltro.getCategoria() != null && !pecaFiltro.getCategoria().trim().isEmpty()) {
                countQuery.setParameter("cat", pecaFiltro.getCategoria());
            }
            long totalElements = countQuery.getSingleResult();

            String fetchJpql = "SELECT p " + baseJpql.toString() + "ORDER BY p.ativo DESC, p.nome ASC";
            TypedQuery<Peca> query = entityManager.createQuery(fetchJpql, Peca.class);
            if (pecaFiltro.getNome() != null && !pecaFiltro.getNome().trim().isEmpty()) {
                query.setParameter("termo", pecaFiltro.getNome());
            }
            if (pecaFiltro.getCategoria() != null && !pecaFiltro.getCategoria().trim().isEmpty()) {
                query.setParameter("cat", pecaFiltro.getCategoria());
            }

            query.setFirstResult(page * size);
            query.setMaxResults(size);
            List<Peca> resultList = query.getResultList();

            return new PageDTO<>((List<EntidadeDominio>) (List<?>) resultList, totalElements, size, page);
        }

        long totalElements = entityManager.createQuery("SELECT COUNT(p) FROM Peca p", Long.class).getSingleResult();
        TypedQuery<Peca> query = entityManager.createQuery("SELECT p FROM Peca p ORDER BY p.ativo DESC, p.nome ASC", Peca.class);
        query.setFirstResult(page * size);
        query.setMaxResults(size);
        return new PageDTO<>((List<EntidadeDominio>) (List<?>) query.getResultList(), totalElements, size, page);
    }
}
