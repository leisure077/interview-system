# 带中文分词插件的 Elasticsearch 镜像
#
#   docker compose build elasticsearch
#   docker compose up -d elasticsearch
#
# 版本必须与 docker-compose.yml 里的 ES 版本一致，否则插件装不上
FROM docker.elastic.co/elasticsearch/elasticsearch:7.17.9

# 官方插件发布在 GitHub Releases，国内不可达，改用 Infini Labs 的发布源
RUN bin/elasticsearch-plugin install --batch \
    https://release.infinilabs.com/analysis-ik/stable/elasticsearch-analysis-ik-7.17.9.zip
