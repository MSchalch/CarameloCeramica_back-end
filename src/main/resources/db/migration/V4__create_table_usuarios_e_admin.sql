CREATE TABLE IF NOT EXISTS usuarios (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL DEFAULT NOW(),
    nome VARCHAR(255) NOT NULL,
    login VARCHAR(255) NOT NULL UNIQUE,
    senha VARCHAR(255) NOT NULL,
    perfil VARCHAR(50) NOT NULL, -- 'ADMIN' ou 'CLIENTE'
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    cliente_id BIGINT,
    CONSTRAINT fk_usuarios_cliente FOREIGN KEY (cliente_id) REFERENCES clientes(id) ON DELETE SET NULL
);

-- Inserção do primeiro administrador padrão com senha 123456
INSERT INTO usuarios (data_cadastro, nome, login, senha, perfil, ativo)
VALUES (NOW(), 'Administrador', 'Admin', '123456', 'ADMIN', TRUE)
ON CONFLICT (login) DO NOTHING;

-- Sincronização inicial de clientes já existentes para a tabela de usuários
INSERT INTO usuarios (data_cadastro, nome, login, senha, perfil, ativo, cliente_id)
SELECT data_cadastro, nome, email, senha, 'CLIENTE', ativo, id
FROM clientes
ON CONFLICT (login) DO NOTHING;
