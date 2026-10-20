package br.com.ceramicacaramelo.backend.dao;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.dto.PageDTO;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class ClienteDAO implements IDAO {

    private final EntityManager entityManager;

    public ClienteDAO(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void salvar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente cliente) {
            if (cliente.getEnderecos() != null) {
                cliente.getEnderecos().forEach(e -> e.setCliente(cliente));
            }
            if (cliente.getCartoes() != null) {
                cliente.getCartoes().forEach(c -> c.setCliente(cliente));
            }
            entityManager.persist(cliente);
        }
    }

    @Override
    public void alterar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente cliente) {
            if (cliente.getId() != null) {
                Cliente existente = entityManager.find(Cliente.class, cliente.getId());
                if (existente != null) {
                    if (cliente.getSenha() == null || cliente.getSenha().trim().isEmpty()) {
                        cliente.setSenha(existente.getSenha());
                    }
                    if (cliente.getCodigoCliente() == null || cliente.getCodigoCliente().trim().isEmpty()) {
                        cliente.setCodigoCliente(existente.getCodigoCliente());
                    }
                    if (cliente.getRanking() == null) {
                        cliente.setRanking(existente.getRanking());
                    }
                    if (cliente.getPreferenciasEstilo() == null) {
                        cliente.setPreferenciasEstilo(existente.getPreferenciasEstilo());
                    }
                }
            }
            if (cliente.getEnderecos() != null) {
                cliente.getEnderecos().forEach(e -> e.setCliente(cliente));
            }
            if (cliente.getCartoes() != null) {
                cliente.getCartoes().forEach(c -> c.setCliente(cliente));
            }
            entityManager.merge(cliente);
        }
    }

    @Override
    public void deletar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente) {
            Cliente cliente = entityManager.find(Cliente.class, entidade.getId());
            if (cliente != null) {
                entityManager.remove(cliente);
            }
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<EntidadeDominio> consultar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente clienteFiltro) {
            if (clienteFiltro.getId() != null) {
                Cliente encontrado = entityManager.find(Cliente.class, clienteFiltro.getId());
                if (encontrado != null) {
                    return (List<EntidadeDominio>) (List<?>) List.of(encontrado);
                }
                return List.of();
            }

            StringBuilder jpql = new StringBuilder("SELECT c FROM Cliente c WHERE 1=1 ");
            
            if (clienteFiltro.getNome() != null && !clienteFiltro.getNome().trim().isEmpty()) {
                jpql.append("AND (LOWER(c.nome) LIKE LOWER(CONCAT('%', :termo, '%')) ");
                jpql.append("OR c.cpf LIKE CONCAT('%', :termo, '%') ");
                jpql.append("OR LOWER(c.email) LIKE LOWER(CONCAT('%', :termo, '%'))) ");
            }
            jpql.append("ORDER BY c.ativo DESC, c.nome ASC");

            TypedQuery<Cliente> query = entityManager.createQuery(jpql.toString(), Cliente.class);

            if (clienteFiltro.getNome() != null && !clienteFiltro.getNome().trim().isEmpty()) {
                query.setParameter("termo", clienteFiltro.getNome());
            }

            return (List<EntidadeDominio>) (List<?>) query.getResultList();
        }
        
        return (List<EntidadeDominio>) (List<?>) entityManager.createQuery("SELECT c FROM Cliente c ORDER BY c.ativo DESC, c.nome ASC", Cliente.class).getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public PageDTO<EntidadeDominio> consultarPaginado(EntidadeDominio entidade, int page, int size) {
        if (entidade instanceof Cliente clienteFiltro) {
            StringBuilder baseJpql = new StringBuilder("FROM Cliente c WHERE 1=1 ");
            
            if (clienteFiltro.getNome() != null && !clienteFiltro.getNome().trim().isEmpty()) {
                baseJpql.append("AND (LOWER(c.nome) LIKE LOWER(CONCAT('%', :termo, '%')) ");
                baseJpql.append("OR c.cpf LIKE CONCAT('%', :termo, '%') ");
                baseJpql.append("OR LOWER(c.email) LIKE LOWER(CONCAT('%', :termo, '%'))) ");
            }

            TypedQuery<Long> countQuery = entityManager.createQuery("SELECT COUNT(c) " + baseJpql.toString(), Long.class);
            if (clienteFiltro.getNome() != null && !clienteFiltro.getNome().trim().isEmpty()) {
                countQuery.setParameter("termo", clienteFiltro.getNome());
            }
            long totalElements = countQuery.getSingleResult();

            String fetchJpql = "SELECT c " + baseJpql.toString() + "ORDER BY c.ativo DESC, c.nome ASC";
            TypedQuery<Cliente> query = entityManager.createQuery(fetchJpql, Cliente.class);
            if (clienteFiltro.getNome() != null && !clienteFiltro.getNome().trim().isEmpty()) {
                query.setParameter("termo", clienteFiltro.getNome());
            }
            
            query.setFirstResult(page * size);
            query.setMaxResults(size);
            List<Cliente> resultList = query.getResultList();

            return new PageDTO<>((List<EntidadeDominio>) (List<?>) resultList, totalElements, size, page);
        }
        
        long totalElements = entityManager.createQuery("SELECT COUNT(c) FROM Cliente c", Long.class).getSingleResult();
        TypedQuery<Cliente> query = entityManager.createQuery("SELECT c FROM Cliente c ORDER BY c.ativo DESC, c.nome ASC", Cliente.class);
        query.setFirstResult(page * size);
        query.setMaxResults(size);
        return new PageDTO<>((List<EntidadeDominio>) (List<?>) query.getResultList(), totalElements, size, page);
    }
}
