-- ===================================================================
-- Migration V6: Tabela de Logs de Transação (RNF0012) e Novos Cupons de Teste
-- ===================================================================

-- 1. Criação da tabela de auditoria/logs de transação para operações de escrita (RNF0012)
CREATE TABLE logs_transacao (
    id BIGSERIAL PRIMARY KEY,
    data_hora TIMESTAMP NOT NULL DEFAULT NOW(),
    usuario VARCHAR(255) NOT NULL,
    operacao VARCHAR(50) NOT NULL, -- 'SALVAR', 'ALTERAR', 'EXCLUIR'
    entidade VARCHAR(100) NOT NULL, -- 'Pedido', 'Cliente', 'Peca', etc.
    detalhes TEXT
);

-- 2. Inserção de cupons adicionais de teste para demonstração dos requisitos de pagamento
INSERT INTO cupons (data_cadastro, codigo, tipo, valor, ativo, data_validade)
VALUES 
(NOW(), 'TROCA-50', 'TROCA', 50.00, TRUE, '2027-12-31'),
(NOW(), 'TROCA-15', 'TROCA', 15.00, TRUE, '2027-12-31'),
(NOW(), 'TROCA-200', 'TROCA', 200.00, TRUE, '2027-12-31')
ON CONFLICT (codigo) DO NOTHING;
