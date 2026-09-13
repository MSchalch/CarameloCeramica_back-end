package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;

public class ValidarDadosObrigatoriosClienteStrategy implements IStrategy {
    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente cliente) {
            if (cliente.getNome() == null || cliente.getNome().trim().isEmpty()) {
                return "O nome do cliente é obrigatório.";
            }
            if (cliente.getCpf() == null || cliente.getCpf().trim().isEmpty()) {
                return "O CPF do cliente é obrigatório.";
            }
            if (cliente.getEmail() == null || cliente.getEmail().trim().isEmpty()) {
                return "O e-mail do cliente é obrigatório.";
            }
            // Na alteração (id != null), a senha pode vir vazia se o usuário não quiser alterar
            if (cliente.getId() == null && (cliente.getSenha() == null || cliente.getSenha().trim().isEmpty())) {
                return "A senha do cliente é obrigatória.";
            }
            if (cliente.getDataNascimento() == null) {
                return "A data de nascimento é obrigatória.";
            }
            // A regra RN0026 fala sobre endereço, mas como ele pode vir como lista, validamos se há ao menos 1 no cadastro
            if (cliente.getId() == null && (cliente.getEnderecos() == null || cliente.getEnderecos().isEmpty())) {
                return "Pelo menos um endereço deve ser fornecido no cadastro inicial.";
            }
        }
        return null;
    }
}
