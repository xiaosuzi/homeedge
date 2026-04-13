# HomeEdge Remote - WSL 本地开发环境部署指南

**适合人群**: 初次接触Linux/WSL的开发者  
**预计时间**: 30-60分钟  
**系统要求**: Windows 10/11 + WSL2

---

## 📋 目录

1. [第一步：启用WSL](#第一步启用wsl)
2. [第二步：安装Ubuntu](#第二步安装ubuntu)
3. [第三步：配置Ubuntu基础环境](#第三步配置ubuntu基础环境)
4. [第四步：安装Node.js](#第四步安装nodejs)
5. [第五步：安装Docker](#第五步安装docker)
6. [第六步：安装PostgreSQL和Redis](#第六步安装postgresql和redis)
7. [第七步：拉取代码](#第七步拉取代码)
8. [第八步：配置和启动服务](#第八步配置和启动服务)
9. [第九步：验证部署](#第九步验证部署)
10. [常见问题](#常见问题)

---

## 第一步：启用WSL

### 1.1 以管理员身份打开PowerShell

在Windows搜索栏输入 **"PowerShell"**，右键选择 **"以管理员身份运行"**

### 1.2 执行启用WSL命令

在PowerShell窗口中输入以下命令：

```powershell
wsl --install
```

**注意**：如果提示 `wsl --install 不是内部命令`，先执行：

```powershell
dism.exe /online /enable-feature /featurename:Microsoft-Windows-Subsystem-Linux /all /norestart
dism.exe /online /enable-feature /featurename:VirtualMachinePlatform /all /norestart
```

### 1.3 重启电脑

执行完命令后，**必须重启电脑**才能生效。

---

## 第二步：安装Ubuntu

### 2.1 打开Microsoft Store

在Windows搜索栏输入 **"Microsoft Store"** 并打开

### 2.2 搜索并安装Ubuntu

在搜索框输入 **"Ubuntu"**，选择 **"Ubuntu 22.04 LTS"** 或 **"Ubuntu 20.04 LTS"**，点击 **"安装"**

### 2.3 首次启动配置

安装完成后，从开始菜单打开 **Ubuntu**：

1. 等待安装完成（首次启动需要几分钟）
2. 设置用户名：`xiaosuzi`（你可以用自己喜欢的名字）
3. 设置密码：（输入两次，注意屏幕不显示任何字符是正常的）
4. 记录用户名和密码，**不要丢失！**

---

## 第三步：配置Ubuntu基础环境

### 3.1 打开Ubuntu终端

从开始菜单打开 **Ubuntu**

### 3.2 更新软件源（必做！）

```bash
sudo apt update && sudo apt upgrade -y
```

**解释**：
- `sudo` = 使用管理员权限
- `apt update` = 更新软件包列表
- `apt upgrade -y` = 升级所有软件包

**等待时间**：5-10分钟，取决于网络

### 3.3 安装基础工具

```bash
sudo apt install -y curl wget git unzip
```

### 3.4 配置SSH（可选但推荐）

```bash
sudo apt install -y openssh-server
sudo service ssh start
```

---

## 第四步：安装Node.js

### 4.1 使用nvm安装Node.js（推荐）

nvm可以轻松管理多个Node.js版本：

```bash
# 下载并安装nvm
curl -o- https://raw.githubusercontent.com/nvm-sh/nvm/v0.39.7/install.sh | bash

# 重新加载终端配置
source ~/.bashrc

# 验证nvm安装
nvm --version
```

### 4.2 安装Node.js 18 LTS

```bash
# 安装Node.js 18
nvm install 18

# 使用Node.js 18
nvm use 18

# 验证安装
node --version
npm --version
```

**预期输出**：
```
v18.x.x
9.x.x
```

---

## 第五步：安装Docker

### 5.1 安装Docker Desktop（Windows端）

1. 下载 [Docker Desktop for Windows](https://www.docker.com/products/docker-desktop)
2. 双击安装包安装
3. **重启电脑**

### 5.2 在Docker Desktop中启用WSL集成

1. 打开 **Docker Desktop**
2. 点击右上角 **设置（齿轮图标）**
3. 左侧选择 **Resources** → **WSL Integration**
4. 启用 **Ubuntu** 选项
5. 点击 **Apply & Restart**

### 5.3 在Ubuntu中验证Docker

```bash
# 验证Docker安装
docker --version

# 验证Docker Compose
docker-compose --version
```

**预期输出**：
```
Docker version 24.x.x, build xxxxx
docker-compose version v2.x.x
```

### 5.4 配置Docker镜像加速（国内必需）

创建配置文件：

```bash
sudo mkdir -p /etc/docker
sudo tee /etc/docker/daemon.json <<EOF
{
  "registry-mirrors": [
    "https://docker.mirrors.ustc.edu.cn",
    "https://hub-mirror.c.163.com"
  ]
}
EOF

# 重启Docker
sudo service docker restart
```

---

## 第六步：安装PostgreSQL和Redis

### 6.1 使用Docker安装（推荐）

一行命令启动数据库服务：

```bash
# 创建网络
docker network create homeedge-network

# 启动PostgreSQL
docker run -d \
  --name homeedge-postgres \
  --network homeedge-network \
  -e POSTGRES_DB=homeedge \
  -e POSTGRES_USER=homeedge \
  -e POSTGRES_PASSWORD=dev_password_123 \
  -p 5432:5432 \
  postgres:15-alpine

# 启动Redis
docker run -d \
  --name homeedge-redis \
  --network homeedge-network \
  -e REDIS_PASSWORD=dev_redis_password_123 \
  -p 6379:6379 \
  redis:7-alpine \
  redis-server --requirepass dev_redis_password_123
```

### 6.2 验证数据库运行

```bash
# 检查容器状态
docker ps

# 测试PostgreSQL连接
docker exec -it homeedge-postgres psql -U homeedge -d homeedge -c "SELECT version();"

# 测试Redis连接
docker exec -it homeedge-redis redis-cli -a dev_redis_password_123 ping
```

**预期输出**：
```
PONG
```

---

## 第七步：拉取代码

### 7.1 安装Git（如果还没有）

```bash
sudo apt install -y git
```

### 7.2 配置Git

```bash
# 配置用户名和邮箱
git config --global user.name "Your Name"
git config --global user.email "your.email@example.com"
```

### 7.3 拉取代码

```bash
# 进入主目录
cd ~

# 克隆代码
git clone https://github.com/xiaosuzi/homeedge.git

# 进入项目目录
cd homeedge
```

---

## 第八步：配置和启动服务

### 8.1 进入服务器目录

```bash
cd homeedge/cloud-server
```

### 8.2 创建环境配置文件

```bash
# 复制配置模板
cp .env.example .env
```

### 8.3 编辑配置文件

```bash
nano .env
```

**按键盘 ↓ 移动到对应行，修改以下内容**：

```env
# ===== 必填项 =====

# 运行环境
NODE_ENV=development

# 数据库密码
DB_PASSWORD=dev_password_123

# Redis密码
REDIS_PASSWORD=dev_redis_password_123

# JWT密钥（随便填一串随机字符，至少32位）
JWT_SECRET=dev_jwt_secret_key_for_testing_only_123456

# 允许所有源（开发环境）
CORS_ORIGIN=*
```

**修改完成后**：
- 按 `Ctrl + O` 保存
- 按 `Enter` 确认
- 按 `Ctrl + X` 退出

### 8.4 安装依赖

```bash
npm install
```

**等待时间**：3-5分钟，取决于网络

### 8.5 启动服务器

```bash
npm start
```

**预期输出**：
```
╔════════════════════════════════════════════════════════════╗
║         HomeEdge Server v4.1.0 Secure             ║
╠════════════════════════════════════════════════════════════╣
║  HTTP Server:     http://localhost:3001                  ║
║  WebSocket:       ws://localhost:3001                    ║
╚════════════════════════════════════════════════════════════╝
```

### 8.6 测试访问

打开Windows浏览器，访问：

```
http://localhost:3001
```

**注意**：localhost是Windows访问WSL服务的快捷方式，如果不行，尝试：

```
http://127.0.0.1:3001
```

---

## 第九步：验证部署

### 9.1 检查API健康状态

在Windows浏览器访问：

```
http://127.0.0.1:3001/api/health
```

**预期响应**：
```json
{"success":true,"status":"healthy"}
```

### 9.2 查看设备列表（空列表）

```
http://127.0.0.1:3001/api/devices
```

**预期响应**：
```json
{"success":true,"devices":[]}
```

### 9.3 让服务器一直在后台运行

按 `Ctrl + C` 停止当前服务器，然后：

```bash
# 使用screen保持后台运行
sudo apt install -y screen
screen -S homeedge

# 重新启动
npm start

# 按 Ctrl + A 然后按 D 可以退出screen
```

**以后恢复screen**：
```bash
screen -r homeedge
```

---

## 常见问题

### Q1: Ubuntu启动报错 "Installation failed"

**解决**：
1. 打开Windows功能
2. 确保勾选 **"适用于Linux的Windows子系统"**
3. 重启电脑

### Q2: npm install 报错 "EACCES permission denied"

**解决**：
```bash
mkdir ~/.npm-global
npm config set prefix '~/.npm-global'
echo 'export PATH=~/.npm-global/bin:$PATH' >> ~/.bashrc
source ~/.bashrc
```

### Q3: Docker容器无法启动

**解决**：
```bash
# 重启Docker服务
sudo service docker restart

# 检查容器日志
docker logs homeedge-postgres
docker logs homeedge-redis
```

### Q4: PostgreSQL连接被拒绝

**解决**：
```bash
# 检查PostgreSQL是否运行
docker ps | grep postgres

# 重启容器
docker restart homeedge-postgres
```

### Q5: 端口3001已被占用

**解决**：
```bash
# 查看占用端口的进程
sudo lsof -i :3001

# 结束进程或修改.env中的PORT
```

### Q6: 如何重置所有数据

```bash
# 删除所有容器
docker rm -f homeedge-postgres homeedge-redis

# 重新创建
# (然后重新执行第六步的启动命令)
```

### Q7: Git克隆失败

**解决**：
```bash
# 配置Git代理（如果网络需要）
git config --global https.proxy http://127.0.0.1:7890
git config --global http.proxy http://127.0.0.1:7890
```

---

## 快速命令参考

```bash
# 启动所有服务
docker start homeedge-postgres homeedge-redis

# 启动应用
cd ~/homeedge/cloud-server && npm start

# 查看运行状态
docker ps
screen -ls

# 查看日志
docker logs homeedge-postgres
docker logs homeedge-redis

# 停止服务
docker stop homeedge-postgres homeedge-redis
```

---

## 下一步

- [配置详解](../CONFIGURATION.md) - 了解所有配置选项
- [快速开始](../deployment/QUICK_START.md) - 完整部署指南
- 部署Android Agent到真机进行测试

---

**祝你部署顺利！** 🚀
