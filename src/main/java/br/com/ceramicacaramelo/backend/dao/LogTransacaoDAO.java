package br.com.ceramicacaramelo.backend.dao;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.LogTransacao;
import br.com.ceramicacaramelo.backend.dto.PageDTO;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class LogTransacaoDAO implements IDAO {

    private final EntityManager entityManager;

    public LogTransacaoDAO(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void salvar(EntidadeDominio entidade) {
        if (entidade instanceof LogTransacao) {
            entityManager.persist(entidade);
        }
    }

    @Override
    public void alterar(EntidadeDominio entidade) {
        if (entidade instanceof LogTransacao) {
            entityManager.merge(entidade);
        }
    }

    @Override
    public void deletar(EntidadeDominio entidade) {
        if (entidade instanceof LogTransacao) {
            LogTransacao log = entityManager.find(LogTransacao.class, entidade.getId());
            if (log != null) {
                entityManager.remove(log);
            }
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<EntidadeDominio> consultar(EntidadeDominio entidade) {
        return (List<EntidadeDominio>) (List<?>) entityManager.createQuery(
            "SELECT l FROM LogTransacao l ORDER BY l.id DESC", LogTransacao.class
        ).getResultList();
    }

    @Override
    public PageDTO<EntidadeDominio> consultarPaginado(EntidadeDominio entidade, int page, int size) {
        List<EntidadeDominio> lista = consultar(entidade);
        int total = lista.size();
        int from = Math.min(page * size, total);
        int to = Math.min(from + size, total);
        return new PageDTO<>(lista.subList(from, to), total, size, page);
    }
}
