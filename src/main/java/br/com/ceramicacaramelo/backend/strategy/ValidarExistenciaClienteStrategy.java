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
            // Preservar endereços se não vieram na requisição
            if (cliente.getEnderecos() == null || cliente.getEnderecos().isEmpty()) {
                cliente.setEnderecos(existente.getEnderecos());
            }
            // Preservar cartões se não vieram na requisição
            if (cliente.getCartoes() == null || cliente.getCartoes().isEmpty()) {
                cliente.setCartoes(existente.getCartoes());
            }
            // Preservar ranking e status se vierem nulos
            if (cliente.getRanking() == null) {
                cliente.setRanking(existente.getRanking());
            }
            if (cliente.getAtivo() == null) {
                cliente.setAtivo(existente.getAtivo());
            }
        }
        return null;
    }
}
