package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import jakarta.persistence.EntityManager;
import jakarta.persistence.NoResultException;

public class ValidarEmailUnicoStrategy implements IStrategy {

    private final EntityManager entityManager;

    public ValidarEmailUnicoStrategy(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente cliente) {
            try {
                String jpql = "SELECT c FROM Cliente c WHERE c.email = :email";
                if (cliente.getId() != null) {
                    jpql += " AND c.id != :id";
                }
                var query = entityManager.createQuery(jpql, Cliente.class);
                query.setParameter("email", cliente.getEmail());
                if (cliente.getId() != null) {
                    query.setParameter("id", cliente.getId());
                }
                
                Cliente existente = query.getSingleResult();
                if (existente != null) {
                    return "Já existe um cliente cadastrado com o e-mail informado.";
                }
            } catch (NoResultException e) {
                return null; // Email liberado
            }
        }
        return null;
    }
}
