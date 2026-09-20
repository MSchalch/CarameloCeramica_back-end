package br.com.ceramicacaramelo.backend.dao;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.Usuario;
import br.com.ceramicacaramelo.backend.dto.PageDTO;
import jakarta.persistence.EntityManager;
import jakarta.persistence.NoResultException;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class UsuarioDAO implements IDAO {

    private final EntityManager entityManager;

    public UsuarioDAO(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void salvar(EntidadeDominio entidade) {
        if (entidade instanceof Usuario usuario) {
            entityManager.persist(usuario);
        }
    }

    @Override
    public void alterar(EntidadeDominio entidade) {
        if (entidade instanceof Usuario usuario) {
            entityManager.merge(usuario);
        }
    }

    @Override
    public void deletar(EntidadeDominio entidade) {
        if (entidade instanceof Usuario) {
            Usuario usuario = entityManager.find(Usuario.class, entidade.getId());
            if (usuario != null) {
                entityManager.remove(usuario);
            }
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<EntidadeDominio> consultar(EntidadeDominio entidade) {
        if (entidade instanceof Usuario usuarioFiltro) {
            if (usuarioFiltro.getId() != null) {
                Usuario encontrado = entityManager.find(Usuario.class, usuarioFiltro.getId());
                if (encontrado != null) {
                    return (List<EntidadeDominio>) (List<?>) List.of(encontrado);
                }
                return List.of();
            }

            StringBuilder jpql = new StringBuilder("SELECT u FROM Usuario u WHERE 1=1 ");
            if (usuarioFiltro.getPerfil() != null && !usuarioFiltro.getPerfil().trim().isEmpty()) {
                jpql.append("AND u.perfil = :perfil ");
            }
            if (usuarioFiltro.getLogin() != null && !usuarioFiltro.getLogin().trim().isEmpty()) {
                jpql.append("AND (LOWER(u.login) = LOWER(:login) OR LOWER(u.nome) LIKE LOWER(CONCAT('%', :login, '%'))) ");
            }
            jpql.append("ORDER BY u.dataCadastro DESC");

            TypedQuery<Usuario> query = entityManager.createQuery(jpql.toString(), Usuario.class);
            if (usuarioFiltro.getPerfil() != null && !usuarioFiltro.getPerfil().trim().isEmpty()) {
                query.setParameter("perfil", usuarioFiltro.getPerfil());
            }
            if (usuarioFiltro.getLogin() != null && !usuarioFiltro.getLogin().trim().isEmpty()) {
                query.setParameter("login", usuarioFiltro.getLogin());
            }

            return (List<EntidadeDominio>) (List<?>) query.getResultList();
        }

        return (List<EntidadeDominio>) (List<?>) entityManager.createQuery("SELECT u FROM Usuario u ORDER BY u.dataCadastro DESC", Usuario.class).getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public PageDTO<EntidadeDominio> consultarPaginado(EntidadeDominio entidade, int page, int size) {
        StringBuilder countJpql = new StringBuilder("SELECT COUNT(u) FROM Usuario u WHERE 1=1 ");
        StringBuilder fetchJpql = new StringBuilder("SELECT u FROM Usuario u WHERE 1=1 ");

        if (entidade instanceof Usuario usuarioFiltro) {
            if (usuarioFiltro.getPerfil() != null && !usuarioFiltro.getPerfil().trim().isEmpty()) {
                countJpql.append("AND u.perfil = :perfil ");
                fetchJpql.append("AND u.perfil = :perfil ");
            }
            if (usuarioFiltro.getLogin() != null && !usuarioFiltro.getLogin().trim().isEmpty()) {
                countJpql.append("AND (LOWER(u.login) = LOWER(:login) OR LOWER(u.nome) LIKE LOWER(CONCAT('%', :login, '%'))) ");
                fetchJpql.append("AND (LOWER(u.login) = LOWER(:login) OR LOWER(u.nome) LIKE LOWER(CONCAT('%', :login, '%'))) ");
            }

            TypedQuery<Long> countQuery = entityManager.createQuery(countJpql.toString(), Long.class);
            TypedQuery<Usuario> query = entityManager.createQuery(fetchJpql.toString() + "ORDER BY u.dataCadastro DESC", Usuario.class);

            if (usuarioFiltro.getPerfil() != null && !usuarioFiltro.getPerfil().trim().isEmpty()) {
                countQuery.setParameter("perfil", usuarioFiltro.getPerfil());
                query.setParameter("perfil", usuarioFiltro.getPerfil());
            }
            if (usuarioFiltro.getLogin() != null && !usuarioFiltro.getLogin().trim().isEmpty()) {
                countQuery.setParameter("login", usuarioFiltro.getLogin());
                query.setParameter("login", usuarioFiltro.getLogin());
            }

            long total = countQuery.getSingleResult();
            query.setFirstResult(page * size);
            query.setMaxResults(size);

            return new PageDTO<>((List<EntidadeDominio>) (List<?>) query.getResultList(), total, size, page);
        }

        long total = entityManager.createQuery("SELECT COUNT(u) FROM Usuario u", Long.class).getSingleResult();
        TypedQuery<Usuario> query = entityManager.createQuery("SELECT u FROM Usuario u ORDER BY u.dataCadastro DESC", Usuario.class);
        query.setFirstResult(page * size);
        query.setMaxResults(size);
        return new PageDTO<>((List<EntidadeDominio>) (List<?>) query.getResultList(), total, size, page);
    }

    public Usuario buscarPorLogin(String login) {
        if (login == null || login.trim().isEmpty()) {
            return null;
        }
        try {
            return entityManager.createQuery(
                "SELECT u FROM Usuario u WHERE LOWER(TRIM(u.login)) = LOWER(TRIM(:login))", Usuario.class)
                .setParameter("login", login)
                .getSingleResult();
        } catch (NoResultException e) {
            return null;
        }
    }

    public Usuario buscarPorClienteId(Long clienteId) {
        if (clienteId == null) {
            return null;
        }
        try {
            return entityManager.createQuery(
                "SELECT u FROM Usuario u WHERE u.clienteId = :clienteId", Usuario.class)
                .setParameter("clienteId", clienteId)
                .getSingleResult();
        } catch (NoResultException e) {
            return null;
        }
    }
}
