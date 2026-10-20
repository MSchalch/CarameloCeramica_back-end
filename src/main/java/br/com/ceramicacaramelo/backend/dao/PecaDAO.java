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

    private void appendFiltros(StringBuilder jpql, Peca pecaFiltro) {
        if (pecaFiltro.getNome() != null && !pecaFiltro.getNome().trim().isEmpty()) {
            jpql.append("AND (LOWER(p.nome) LIKE LOWER(CONCAT('%', :termo, '%')) ");
            jpql.append("OR LOWER(p.sku) LIKE LOWER(CONCAT('%', :termo, '%')) ");
            jpql.append("OR LOWER(p.categoria) LIKE LOWER(CONCAT('%', :termo, '%')) ");
            jpql.append("OR LOWER(p.artesaoMarca) LIKE LOWER(CONCAT('%', :termo, '%')) ");
            jpql.append("OR LOWER(p.tipoArgila) LIKE LOWER(CONCAT('%', :termo, '%')) ");
            jpql.append("OR LOWER(p.tipoEsmalte) LIKE LOWER(CONCAT('%', :termo, '%')) ");
            jpql.append("OR LOWER(p.grupoPrecificacao) LIKE LOWER(CONCAT('%', :termo, '%'))) ");
        }

        if (pecaFiltro.getCategoria() != null && !pecaFiltro.getCategoria().trim().isEmpty()) {
            jpql.append("AND (LOWER(p.categoria) = LOWER(:cat) OR EXISTS (SELECT c FROM p.categoriasAdicionais c WHERE LOWER(c) = LOWER(:cat))) ");
        }

        if (pecaFiltro.getTipoArgila() != null && !pecaFiltro.getTipoArgila().trim().isEmpty()) {
            jpql.append("AND LOWER(p.tipoArgila) LIKE LOWER(CONCAT('%', :argila, '%')) ");
        }

        if (pecaFiltro.getTipoEsmalte() != null && !pecaFiltro.getTipoEsmalte().trim().isEmpty()) {
            jpql.append("AND LOWER(p.tipoEsmalte) LIKE LOWER(CONCAT('%', :esmalte, '%')) ");
        }

        if (pecaFiltro.getGrupoPrecificacao() != null && !pecaFiltro.getGrupoPrecificacao().trim().isEmpty()) {
            jpql.append("AND LOWER(p.grupoPrecificacao) = LOWER(:grupo) ");
        }

        if (pecaFiltro.getVaiAoForno() != null) {
            jpql.append("AND p.vaiAoForno = :forno ");
        }

        if (pecaFiltro.getVaiAoMicroondas() != null) {
            jpql.append("AND p.vaiAoMicroondas = :micro ");
        }
    }

    private void bindParametros(TypedQuery<?> query, Peca pecaFiltro) {
        if (pecaFiltro.getNome() != null && !pecaFiltro.getNome().trim().isEmpty()) {
            query.setParameter("termo", pecaFiltro.getNome());
        }
        if (pecaFiltro.getCategoria() != null && !pecaFiltro.getCategoria().trim().isEmpty()) {
            query.setParameter("cat", pecaFiltro.getCategoria());
        }
        if (pecaFiltro.getTipoArgila() != null && !pecaFiltro.getTipoArgila().trim().isEmpty()) {
            query.setParameter("argila", pecaFiltro.getTipoArgila());
        }
        if (pecaFiltro.getTipoEsmalte() != null && !pecaFiltro.getTipoEsmalte().trim().isEmpty()) {
            query.setParameter("esmalte", pecaFiltro.getTipoEsmalte());
        }
        if (pecaFiltro.getGrupoPrecificacao() != null && !pecaFiltro.getGrupoPrecificacao().trim().isEmpty()) {
            query.setParameter("grupo", pecaFiltro.getGrupoPrecificacao());
        }
        if (pecaFiltro.getVaiAoForno() != null) {
            query.setParameter("forno", pecaFiltro.getVaiAoForno());
        }
        if (pecaFiltro.getVaiAoMicroondas() != null) {
            query.setParameter("micro", pecaFiltro.getVaiAoMicroondas());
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
            appendFiltros(jpql, pecaFiltro);
            jpql.append("ORDER BY p.ativo DESC, p.nome ASC");

            TypedQuery<Peca> query = entityManager.createQuery(jpql.toString(), Peca.class);
            bindParametros(query, pecaFiltro);

            return (List<EntidadeDominio>) (List<?>) query.getResultList();
        }

        return (List<EntidadeDominio>) (List<?>) entityManager.createQuery("SELECT p FROM Peca p ORDER BY p.ativo DESC, p.nome ASC", Peca.class).getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public PageDTO<EntidadeDominio> consultarPaginado(EntidadeDominio entidade, int page, int size) {
        if (entidade instanceof Peca pecaFiltro) {
            StringBuilder baseJpql = new StringBuilder("FROM Peca p WHERE 1=1 ");
            appendFiltros(baseJpql, pecaFiltro);

            TypedQuery<Long> countQuery = entityManager.createQuery("SELECT COUNT(p) " + baseJpql.toString(), Long.class);
            bindParametros(countQuery, pecaFiltro);
            long totalElements = countQuery.getSingleResult();

            String fetchJpql = "SELECT p " + baseJpql.toString() + "ORDER BY p.ativo DESC, p.nome ASC";
            TypedQuery<Peca> query = entityManager.createQuery(fetchJpql, Peca.class);
            bindParametros(query, pecaFiltro);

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
