package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import jakarta.persistence.EntityManager;

public class ValidarExistenciaClienteStrategy implements IStrategy {

    private final EntityManager entityManager;

    public ValidarExistenciaClienteStrategy(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente cliente) {
            if (cliente.getId() == null) {
                return "ID do cliente é obrigatório para esta operação.";
            }
            Cliente existente = entityManager.find(Cliente.class, cliente.getId());
            if (existente == null) {
                return "Cliente não encontrado na base de dados.";
            }
            
            // Para alteração, queremos preservar os dados que não vieram, ou injetar os dados de criação
            if (cliente.getDataCadastro() == null) {
                cliente.setDataCadastro(existente.getDataCadastro());
            }
            if (cliente.getCodigoCliente() == null) {
                cliente.setCodigoCliente(existente.getCodigoCliente());
            }
            // Preservar senha se veio vazia
            if (cliente.getSenha() == null || cliente.getSenha().trim().isEmpty()) {
                cliente.setSenha(existente.getSenha());
            }
        }
        return null;
    }
}
