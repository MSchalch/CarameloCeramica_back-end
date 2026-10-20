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

            // Validação de 11 dígitos e formatação automática no padrão xxx.xxx.xxx-xx
            String cpfLimpo = cliente.getCpf().replaceAll("\\D", "");
            if (cpfLimpo.length() != 11) {
                return "O CPF deve conter exatamente 11 dígitos numéricos.";
            }
            String cpfFormatado = String.format("%s.%s.%s-%s",
                    cpfLimpo.substring(0, 3),
                    cpfLimpo.substring(3, 6),
                    cpfLimpo.substring(6, 9),
                    cpfLimpo.substring(9, 11));
            cliente.setCpf(cpfFormatado);
            if (cliente.getEmail() == null || cliente.getEmail().trim().isEmpty()) {
                return "O e-mail do cliente é obrigatório.";
            }
            if (!cliente.getEmail().trim().matches("^[\\w-\\.]+@([\\w-]+\\.)+[\\w-]{2,4}$")) {
                return "Formato de e-mail inválido.";
            }

            if (cliente.getTelefone() == null || cliente.getTelefone().trim().isEmpty()) {
                return "O telefone do cliente é obrigatório.";
            }

            if (cliente.getGenero() == null || cliente.getGenero().trim().isEmpty()) {
                return "O gênero do cliente é obrigatório (RN0026).";
            }

            if (cliente.getDataNascimento() == null) {
                return "A data de nascimento é obrigatória.";
            }
            if (cliente.getDataNascimento().isAfter(java.time.LocalDate.now())) {
                return "A data de nascimento não pode ser posterior à data atual.";
            }

            // RNF0031: Senha forte (mínimo 8 caracteres, maiúsculas, minúsculas e especiais)
            if (cliente.getId() == null) {
                if (cliente.getSenha() == null || cliente.getSenha().trim().isEmpty()) {
                    return "A senha do cliente é obrigatória.";
                }
                if (!isSenhaForte(cliente.getSenha())) {
                    return "A senha deve conter no mínimo 8 caracteres, incluindo letras maiúsculas, minúsculas e caracteres especiais (RNF0031).";
                }
            } else if (cliente.getSenha() != null && !cliente.getSenha().trim().isEmpty()
                    && !cliente.getSenha().equals("123456")
                    && !cliente.getSenha().startsWith("{SHA256}")) {
                if (!isSenhaForte(cliente.getSenha())) {
                    return "A senha deve conter no mínimo 8 caracteres, incluindo letras maiúsculas, minúsculas e caracteres especiais (RNF0031).";
                }
            }

            // Regras de Endereço (RN0021, RN0022, RN0026)
            if (cliente.getId() == null) {
                if (cliente.getEnderecos() == null || cliente.getEnderecos().isEmpty()) {
                    return "Pelo menos um endereço deve ser fornecido no cadastro inicial (RN0026).";
                }
                boolean temCobranca = cliente.getEnderecos().stream().anyMatch(e ->
                        e.getTipoEndereco() == br.com.ceramicacaramelo.backend.domain.Endereco.TipoEndereco.COBRANCA ||
                        e.getTipoEndereco() == br.com.ceramicacaramelo.backend.domain.Endereco.TipoEndereco.AMBOS);
                boolean temEntrega = cliente.getEnderecos().stream().anyMatch(e ->
                        e.getTipoEndereco() == br.com.ceramicacaramelo.backend.domain.Endereco.TipoEndereco.ENTREGA ||
                        e.getTipoEndereco() == br.com.ceramicacaramelo.backend.domain.Endereco.TipoEndereco.AMBOS);

                if (!temCobranca) {
                    return "É obrigatório cadastrar pelo menos um endereço de cobrança (RN0021).";
                }
                if (!temEntrega) {
                    return "É obrigatório cadastrar pelo menos um endereço de entrega (RN0022).";
                }
            }

            // RN0024 e RN0025: Validação de cartões de crédito e bandeiras permitidas
            if (cliente.getCartoes() != null && !cliente.getCartoes().isEmpty()) {
                java.util.Set<String> bandeirasPermitidas = java.util.Set.of("VISA", "MASTERCARD", "ELO", "AMEX", "HIPERCARD");
                for (var cartao : cliente.getCartoes()) {
                    if (cartao.getBandeira() == null || !bandeirasPermitidas.contains(cartao.getBandeira().trim().toUpperCase())) {
                        return "Regra RN0025: Bandeira de cartão não permitida. Utilize apenas bandeiras cadastradas no sistema (VISA, MASTERCARD, ELO, AMEX, HIPERCARD).";
                    }
                }
            }
        }
        return null;
    }

    /**
     * RNF0031: Mínimo de 8 caracteres, maiúsculas, minúsculas e especiais.
     */
    private boolean isSenhaForte(String senha) {
        if (senha == null || senha.length() < 8) {
            return false;
        }
        boolean temMinuscula = senha.chars().anyMatch(Character::isLowerCase);
        boolean temMaiuscula = senha.chars().anyMatch(Character::isUpperCase);
        boolean temEspecial = senha.chars().anyMatch(ch -> !Character.isLetterOrDigit(ch));
        return temMinuscula && temMaiuscula && temEspecial;
    }
}
