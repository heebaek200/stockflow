# #84 AWS 시연 환경 CI/CD

[이슈 #84](https://github.com/heebaek200/stockflow/issues/84) · [최초 배포 기록](issue-83-aws-demo-first-deploy.md) · [운영 매뉴얼](aws-demo-operations.md)

Foundation CI를 통과한 커밋을 GitHub Actions에서 수동 배포한다. 배포 커밋과 산출물을 연결하고 HTTPS 화면과 핵심 API를 검증한다. CI 또는 스키마 검사 실패 시 새 버전 적용을 중단하고, 배포 실패 시 호환되는 이전 앱 버전으로 복구하는 절차를 검증한다.

| 작업 | 시작 위치와 필요한 접근 권한 |
|---|---|
| 기존 시연 환경에 배포 | 저장소 쓰기 권한으로 [배포와 복구 검증](#deploy-and-recover)을 따른다. 워크플로가 `main`에 병합되고 EC2·RDS·SSM이 준비되어 있어야 한다. |
| 시연 환경을 새로 구성 | [#83 최초 배포](issue-83-aws-demo-first-deploy.md) 후 [SSM 연결 설정](#ssm-setup)부터 09단계까지 진행한다. 시연 AWS 프로젝트의 CLI 로그인과 IAM 역할·정책 관리 권한, EC2 SSH 접근, GitHub 저장소 시크릿 관리 권한이 필요하다. |

## 01. 기존 CI 기준 확인

1. GitHub 저장소의 **Actions → Foundation CI**에서 `main` 브랜치의 `push` 실행을 연다.
2. 실행 요약에서 커밋 SHA와 `backend`, `frontend` 잡의 성공 여부를 확인한다.
3. 실행 요약을 `step-01-foundation-ci-main.png`로 캡처한다. 캡처에는 브랜치, 커밋, 두 잡의 결과가 보여야 한다.

| 확인 항목 | 결과 |
|---|---|
| 기준 커밋 | `541fb2a63569fc4c1b1dd274b68195de44ff0090` (#83 병합) |
| CI 실행 | [Foundation CI #47755941081](https://github.com/heebaek200/stockflow/actions/runs/47755941081), `main`의 `push` |
| 잡 결과 | `backend` 성공, `frontend` 성공 |
| 화면 증빙 | [Foundation CI 실행 요약](../qa/infrastructure/issue-84/step-01-foundation-ci-main.png) |

## 02. 시연 서버의 백엔드 이미지 확인

배포 전 백엔드의 상태와 이미지 식별자를 기록해 복구 검증에 사용한다. EC2가 실행 중이면 기존 SSH 접속으로 아래 명령을 실행한다. EC2가 중지 상태라면 그 상태를 기록한다.

```bash
cd ~/stockflow-demo && sudo docker compose ps -a --format 'table {{.Service}}\t{{.Status}}'
```

목록에 `backend`가 있으면 해당 컨테이너의 이미지 태그와 로컬에 기록된 다이제스트를 조회한다.

```bash
backend_id=$(sudo docker compose ps -aq backend)
sudo docker inspect --format '{{.Config.Image}}' "$backend_id" | sed 's|.*/||'
image_id=$(sudo docker inspect --format '{{.Image}}' "$backend_id")
sudo docker image inspect --format '{{range .RepoDigests}}{{println .}}{{end}}' "$image_id" | sed 's/.*@//'
```

| 확인 항목 | 결과 |
|---|---|
| 컨테이너 상태 | `backend`, `redis` 모두 `Up` |
| 실행 중인 백엔드 이미지 | `stockflow-demo:0f674bf71752730f37ac1a28c9b876bab130d100-preview-3` |
| 로컬 `RepoDigests` | `sha256:aa1dfb32cf872bc227d21546a8a3739ae1533577a384c8c4d93c2d2cf2d23c15` |
| 화면 증빙 | [기존 백엔드 이미지 조회](../qa/infrastructure/issue-84/step-02-existing-backend-image.png) |

다이제스트는 #83에서 기록한 ECR 다이제스트의 접두사와 일치한다. 이 이미지를 복구 후보로 기록했다. 재다운로드와 복구 후 HTTPS·API 동작은 검증 대기다.

<a id="ssm-setup"></a>

## 03. EC2의 Systems Manager 연결 상태 확인

GitHub Actions에서 기존 SSH 인바운드 규칙을 넓히지 않고 EC2에 배포 명령을 전달하는 방법으로 Systems Manager Run Command를 검토한다. 현재 노드가 명령을 받을 수 있는 상태인지 먼저 확인한다. [AWS Run Command 준비 상태 확인](https://docs.aws.amazon.com/systems-manager/latest/userguide/walkthrough-cli.html)

1. AWS 콘솔에서 리전을 시드니(`ap-southeast-2`)로 선택한다.
2. **Systems Manager → Fleet Manager → Managed nodes**에서 `stockflow-server-1`의 **SSM Agent ping status**를 확인한다. 이름이 표시되지 않으면 EC2 콘솔의 인스턴스 ID로 찾는다.
3. `Online`, `Connection lost` 또는 목록에 없는 상태를 캡처한다. 인스턴스 ID, IP, AWS 계정 ID를 가린 뒤 `step-03-ssm-managed-node.png`로 저장한다. 조회만 진행한다.

Fleet Manager 화면에 관리형 노드가 0개로 표시됐다. 화면에서 선택된 리전은 확인할 수 없어 SSM 등록 여부는 같은 리전에서 재확인한다. [Fleet Manager 조회 화면](../qa/infrastructure/issue-84/step-03-ssm-managed-node.png)

### 03-1. 리전 및 SSM Agent 확인

콘솔 리전이 시드니이고 대상 인스턴스가 실행 중인지 확인한다. 그 상태에서 목록이 비어 있으면 기존 SSH 세션에서 아래 명령으로 Snap 및 deb 서비스의 등록·실행 상태를 조회한다.

```bash
systemctl show --property=Id,LoadState,ActiveState \
  snap.amazon-ssm-agent.amazon-ssm-agent.service amazon-ssm-agent.service
```

`loaded`와 `active`가 표시되는 서비스가 있는지 확인하고 `step-03a-ssm-agent-status.png`로 남긴다. 두 유닛이 모두 `not-found`인 경우도 기록한다. [AWS SSM Agent 상태 확인](https://docs.aws.amazon.com/systems-manager/latest/userguide/ssm-agent-status-and-restart.html)

터미널 출력에서 Snap 유닛은 `loaded` / `active`, `amazon-ssm-agent.service` 유닛은 `not-found` / `inactive`로 확인됐다. 이 EC2에서는 Snap 방식의 에이전트가 실행 중이다.

### 03-2. 시연 EC2의 IAM 권한 확인

시연 EC2의 인스턴스 프로파일을 사용해 등록 범위를 제한한다. Fleet Manager 상단의 **시작하기**는 통합 콘솔 설정 안내이며, **기본 호스트 관리 구성**은 계정·리전 단위 설정이다. [AWS 인스턴스 권한 구성](https://docs.aws.amazon.com/systems-manager/latest/userguide/setup-instance-permissions.html)

1. 시드니 리전의 **EC2 → 인스턴스 → `stockflow-server-1` → 보안**에서 현재 IAM 역할을 확인한다.
2. 역할 이름을 눌러 **IAM → 역할 → 권한**을 열고 기존 ECR 권한 및 `AmazonSSMManagedInstanceCore` 또는 동등한 SSM 권한의 유무를 확인한다. #83에서 기록한 역할은 `stockflow-demo-ecr-pull`이다.
3. IAM 콘솔에 **기능을 사용할 수 없음**이 표시되어 권한 탭 조회가 막혔다. [IAM 콘솔 제한 화면](../qa/infrastructure/issue-84/step-03b-iam-console-unavailable.png)

### 03-3. AWS CLI에서 IAM 정책 조회

고급 기능을 활성화하면 무료 플랜으로 복귀할 수 없다. 기존 계정 설정으로 먼저 AWS CLI의 읽기 전용 조회를 시도한다. [AWS 무료 플랜 FAQ](https://aws.amazon.com/free/free-tier-faqs/#Advanced_Features)

로컬 PowerShell에서 같은 AWS 계정에 접속하는 기존 프로필로 실행한다. 아래 명령은 역할의 관리형 정책과 인라인 정책 이름만 조회한다. [AWS CLI IAM 정책 조회](https://docs.aws.amazon.com/cli/latest/reference/iam/list-attached-role-policies.html)

```powershell
$profile = '<기존 CLI 프로필 이름>'
$role = 'stockflow-demo-ecr-pull'
aws iam list-attached-role-policies --role-name $role --profile $profile --query 'AttachedPolicies[].PolicyName' --output json
aws iam list-role-policies --role-name $role --profile $profile --query 'PolicyNames' --output json
```

| 조회 | `default` 프로필 실행 결과 |
|---|---|
| 관리형 정책 (`iam:ListAttachedRolePolicies`) | `AccessDenied` |
| 인라인 정책 (`iam:ListRolePolicies`) | `AccessDenied` |

AWS 응답은 두 작업을 허용하는 자격 증명 기반 정책이 현재 CLI 사용자에게 없다고 명시했다. 실행 결과는 사용자 제공 터미널 출력에서 확인했으며, 계정 ID·ARN·요청 식별자를 제외해 위 표에 기록했다.

### 03-4. SSM Agent 등록 조건 진단

기존 EC2 SSH 세션에서 진단을 실행해 인스턴스 메타데이터, 자격 증명, Systems Manager 엔드포인트 연결 결과를 확인한다. [AWS `ssm-cli` 진단 안내](https://docs.aws.amazon.com/systems-manager/latest/userguide/troubleshooting-managed-nodes-using-ssm-cli.html)

```bash
sudo /snap/amazon-ssm-agent/current/ssm-cli get-diagnostics --output table
```

| 확인 항목 | 사용자 제공 진단 결과 |
|---|---|
| EC2 IMDS | 성공. 리전 `ap-southeast-2` |
| SSM 엔드포인트 | `ssm`, `ec2messages`, `ssmmessages`에 연결 성공 |
| AWS 자격 증명 | `stockflow-demo-ecr-pull` 역할의 임시 자격 증명 확인 |
| SSM Agent | 실행 중. 버전 `3.3.4793.0` |

자격 증명 확인은 역할의 SSM API 호출 권한이나 등록 성공까지 검증하지 않는다.

### 03-5. SSM Agent 로그에서 등록 오류 확인

기존 EC2 SSH 세션에서 등록과 권한 관련 메시지를 조회한다. [AWS SSM Agent 로그 위치](https://docs.aws.amazon.com/systems-manager/latest/userguide/troubleshooting-ssm-agent.html)

```bash
sudo grep -Ei 'UpdateInstanceInformation|AccessDenied|not authorized|register|failed to refresh' \
  /var/log/amazon/ssm/amazon-ssm-agent.log | tail -n 20
```

| 호출 | 사용자 제공 로그 결과 |
|---|---|
| `ssm:UpdateInstanceInformation` | `AccessDeniedException`. EC2의 `stockflow-demo-ecr-pull` 역할에 해당 작업을 허용하는 자격 증명 기반 정책이 없다. |
| `RequestManagedInstanceRoleToken` | `AccessDeniedException`. 대체 경로의 Systems Manager 인스턴스 관리 역할이 구성되지 않았다. |

### 03-6. 프로젝트 로그인으로 역할 조회 재시도

로컬 PowerShell에서 AWS CLI v2의 `aws login --profile stockflow-project`를 실행하고 브라우저에서 시연 EC2가 있는 AWS 프로젝트를 선택한다. AWS CLI가 기본 리전을 묻는 경우 `ap-southeast-2`를 입력한다. 정책 조회에는 이 프로필을 사용한다. [AWS 프로젝트 CLI 로그인](https://docs.aws.amazon.com/accounts/latest/reference/sign-in-new.html)

프로젝트 임시 자격 증명으로 관리형 정책 조회에 성공했다. `stockflow-demo-ecr-pull`에 연결된 관리형 정책은 `AmazonEC2ContainerRegistryPullOnly` 하나였다.

### 03-7. 시연 EC2 역할에 SSM 정책 추가

로컬 PowerShell에서 EC2에 이미 연결된 역할에 `AmazonSSMManagedInstanceCore`를 추가한다. 기존 ECR 다운로드 정책을 유지한다. [AWS 인스턴스 권한 구성](https://docs.aws.amazon.com/systems-manager/latest/userguide/setup-instance-permissions.html)

```powershell
aws iam attach-role-policy --role-name stockflow-demo-ecr-pull `
  --policy-arn arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore `
  --profile stockflow-project
if ($LASTEXITCODE -ne 0) { throw 'SSM policy attachment failed.' }

aws iam list-attached-role-policies --role-name stockflow-demo-ecr-pull `
  --profile stockflow-project --query 'AttachedPolicies[].PolicyName' --output json
```

`AmazonSSMManagedInstanceCore` 추가와 `AmazonEC2ContainerRegistryPullOnly` 유지를 확인했다. [EC2 역할 정책 적용 화면](../qa/infrastructure/issue-84/step-03e-ssm-role-policies.png)

### 03-8. Fleet Manager에서 등록 확인

1. 시드니 리전에서 **Systems Manager → Fleet Manager → 관리형 노드**를 새로고침한다.
2. `stockflow-server-1`이 보이지 않으면 기존 EC2 SSH 세션에서 SSM Agent를 재시작하고 잠시 뒤 목록을 새로고침한다.

   ```bash
   sudo systemctl restart snap.amazon-ssm-agent.amazon-ssm-agent.service
   ```

3. 대상 EC2의 **Ping 상태**가 `Online`이면 등록 확인을 완료한다. 인스턴스 ID, IP, AWS 계정 ID를 가린 뒤 `step-03f-ssm-node-online.png`로 남긴다. [AWS 관리형 노드 상태 확인](https://docs.aws.amazon.com/systems-manager/latest/userguide/fleet-manager-troubleshooting-managed-nodes.html)

Fleet Manager에서 관리형 노드 1개와 시연 EC2의 Ping 상태 `Online`을 확인했다. 노드 ID와 이미지 ID가 마스킹된 증빙을 연결했다. [Fleet Manager 등록 확인](../qa/infrastructure/issue-84/step-03f-ssm-node-online.png)

## 04. Run Command 전달 확인

시드니 리전의 **Systems Manager → Run Command → Run command**에서 `AWS-RunShellScript`를 선택한다. 대상은 수동 선택으로 `stockflow-server-1` 한 대를 지정하고, 출력은 콘솔에서 확인한다. [AWS 콘솔에서 Run Command 실행](https://docs.aws.amazon.com/systems-manager/latest/userguide/running-commands-console.html)

```sh
printf '%s\n' 'stockflow-ssm-ok'
```

명령 요약에서 대상 1개, 완료 1개, 오류 0개와 대상 상태 `Success`를 확인했다. [Run Command 실행 요약](../qa/infrastructure/issue-84/step-04-ssm-run-command.png)

### 04-1. 대상 노드 표준 출력 확인

기존 명령 상세 화면의 **대상 및 출력**에서 성공한 행을 선택한 뒤 **출력 보기**를 연다. 응답 코드 `0`과 표준 출력 `stockflow-ssm-ok`를 확인했다. [Run Command 표준 출력](../qa/infrastructure/issue-84/step-04a-ssm-run-command-output.png)

## 05. GitHub Actions OIDC 공급자 조회

GitHub Actions는 OIDC로 AWS 임시 자격 증명을 받도록 구성한다. 먼저 같은 AWS 계정에 GitHub OIDC 공급자가 등록되어 있는지 조회한다. [GitHub Actions의 AWS OIDC 설정](https://docs.github.com/en/actions/how-tos/secure-your-work/security-harden-deployments/oidc-in-aws)

로컬 PowerShell에서 다음 명령을 실행한다. 결과는 GitHub 공급자 개수만 출력한다. [AWS CLI OIDC 공급자 조회](https://docs.aws.amazon.com/cli/latest/reference/iam/list-open-id-connect-providers.html)

```powershell
aws iam list-open-id-connect-providers --profile stockflow-project `
  --query "length(OpenIDConnectProviderList[?ends_with(Arn, '/token.actions.githubusercontent.com')])" `
  --output json
```

조회 결과 `0`으로 GitHub OIDC 공급자가 등록되어 있지 않음을 확인했다.

### 05-1. GitHub OIDC 공급자 등록

로컬 PowerShell에서 GitHub OIDC 발급자와 AWS STS 대상(`audience`)을 등록한다. 등록 결과에서는 발급자와 대상만 출력한다. [AWS CLI OIDC 공급자 등록](https://docs.aws.amazon.com/cli/latest/reference/iam/create-open-id-connect-provider.html)

```powershell
$providerArn = aws iam create-open-id-connect-provider --profile stockflow-project `
  --url 'https://token.actions.githubusercontent.com' --client-id-list 'sts.amazonaws.com' `
  --query 'OpenIDConnectProviderArn' --output text
if ($LASTEXITCODE -ne 0) { throw 'GitHub OIDC provider creation failed.' }

aws iam get-open-id-connect-provider --profile stockflow-project `
  --open-id-connect-provider-arn $providerArn `
  --query '{Issuer:Url,Audience:ClientIDList}' --output json
```

발급자 `token.actions.githubusercontent.com`과 대상 `sts.amazonaws.com`을 사용자 제공 CLI 출력에서 확인했다.

## 06. `main` 전용 배포 IAM 역할 생성

배포용 역할 `stockflow-demo-github-deploy`의 신뢰 정책은 OIDC 대상 `sts.amazonaws.com`과 `heebaek200/stockflow`의 `main` 브랜치를 정확히 일치시킨다. 이 저장소는 2026년 7월 15일 이후에 생성됐고 기본 `sub` 설정을 사용하므로 소유자와 저장소 ID가 포함된 형식을 사용한다. 이 정책에서 배포 잡은 브랜치 기반 `sub`를 사용한다. [GitHub OIDC subject 규칙](https://docs.github.com/en/actions/reference/security/oidc#immutable-subject-claims)

로컬 PowerShell에서 아래 블록을 실행한다. 이번 단계는 역할과 신뢰 정책을 생성한다. ECR과 SSM 권한 부여는 후속 단계에서 진행한다. [AWS CLI 역할 생성](https://docs.aws.amazon.com/cli/latest/reference/iam/create-role.html)

```powershell
$providerArn = aws iam list-open-id-connect-providers --profile stockflow-project `
  --query "OpenIDConnectProviderList[?ends_with(Arn, '/token.actions.githubusercontent.com')].Arn | [0]" `
  --output text
if ($LASTEXITCODE -ne 0 -or !$providerArn -or $providerArn -eq 'None') {
  throw 'GitHub OIDC provider lookup failed.'
}

$trustPolicy = @{
  Version = '2012-10-17'
  Statement = @(@{
    Effect = 'Allow'
    Principal = @{ Federated = $providerArn }
    Action = 'sts:AssumeRoleWithWebIdentity'
    Condition = @{ StringEquals = @{
      'token.actions.githubusercontent.com:aud' = 'sts.amazonaws.com'
      'token.actions.githubusercontent.com:sub' = 'repo:heebaek200@309934709/stockflow@1477420039:ref:refs/heads/main'
    } }
  })
}

$trustFile = [IO.Path]::GetTempFileName()
try {
  $trustPolicy | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $trustFile -Encoding ascii
  aws iam create-role --profile stockflow-project --role-name stockflow-demo-github-deploy `
    --assume-role-policy-document "file://$trustFile" `
    --query '{Role:Role.RoleName,Conditions:Role.AssumeRolePolicyDocument.Statement[0].Condition.StringEquals}' `
    --output json
  if ($LASTEXITCODE -ne 0) { throw 'GitHub deployment role creation failed.' }
} finally {
  Remove-Item -LiteralPath $trustFile
}
```

사용자 제공 CLI 출력에서 역할 생성과 `aud`·`sub` 일치를 확인했다. GitHub Actions의 실제 역할 인수는 검증 대기다.

## 07. 배포 IAM 역할에 ECR 권한 추가

`stockflow-demo-github-deploy` 역할에 레지스트리 인증과 시드니의 `stockflow-demo` 저장소에 대한 이미지 업로드·다이제스트 조회 권한을 부여한다. `GetAuthorizationToken`만 리소스 `*`를 사용한다. [AWS ECR 이미지 업로드에 필요한 IAM 권한](https://docs.aws.amazon.com/AmazonECR/latest/userguide/image-push-iam.html)

로컬 PowerShell에서 실행한다. 저장소 ARN은 기존 리소스에서 읽고 결과 화면에는 정책 이름과 명령문 이름만 표시한다.

```powershell
$repositoryArn = aws ecr describe-repositories --profile stockflow-project `
  --region ap-southeast-2 --repository-names stockflow-demo `
  --query 'repositories[0].repositoryArn' --output text
if ($LASTEXITCODE -ne 0 -or !$repositoryArn -or $repositoryArn -eq 'None') {
  throw 'Demo ECR repository lookup failed.'
}

$ecrPolicy = @{
  Version = '2012-10-17'
  Statement = @(
    @{
      Sid = 'EcrLogin'
      Effect = 'Allow'
      Action = 'ecr:GetAuthorizationToken'
      Resource = '*'
    }
    @{
      Sid = 'DemoRepositoryPushAndReadDigest'
      Effect = 'Allow'
      Action = @(
        'ecr:BatchCheckLayerAvailability'
        'ecr:InitiateLayerUpload'
        'ecr:UploadLayerPart'
        'ecr:CompleteLayerUpload'
        'ecr:PutImage'
        'ecr:BatchGetImage'
        'ecr:DescribeImages'
      )
      Resource = $repositoryArn
    }
  )
}

$policyFile = [IO.Path]::GetTempFileName()
try {
  $ecrPolicy | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $policyFile -Encoding ascii
  aws iam put-role-policy --profile stockflow-project --role-name stockflow-demo-github-deploy `
    --policy-name StockFlowDemoEcr --policy-document "file://$policyFile"
  if ($LASTEXITCODE -ne 0) { throw 'GitHub deployment ECR policy update failed.' }
} finally {
  Remove-Item -LiteralPath $policyFile
}

aws iam get-role-policy --profile stockflow-project --role-name stockflow-demo-github-deploy `
  --policy-name StockFlowDemoEcr `
  --query '{Policy:PolicyName,Statements:PolicyDocument.Statement[].Sid}' --output json
```

사용자 제공 CLI 출력에서 `StockFlowDemoEcr`, `EcrLogin`, `DemoRepositoryPushAndReadDigest`를 확인했다. 워크플로의 실제 이미지 업로드는 검증 대기다.

## 08. 배포 IAM 역할에 시연 EC2용 SSM 권한 추가

`ssm:SendCommand`는 시드니의 `AWS-RunShellScript`와 시연 EC2 A·B로 제한한다. 이 문서는 해당 EC2에서 셸 명령을 실행할 수 있으므로 배포 역할의 `main` 신뢰 조건을 유지한다. `ssm:GetCommandInvocation`은 개별 리소스 제한을 지원하지 않아 조회 리전을 시드니로 제한한다. [AWS Run Command 권한 구성](https://docs.aws.amazon.com/systems-manager/latest/userguide/run-command-setting-up.html) · [SSM 작업별 리소스 지원 범위](https://docs.aws.amazon.com/service-authorization/latest/reference/list_awssystemsmanager.html)

로컬 PowerShell에서 실행한다. 계정 ID와 EC2 인스턴스 ID는 현재 계정에서 조회한다. 대상 이름에 일치하는 EC2가 한 대일 때만 정책을 적용한다.

```powershell
$region = 'ap-southeast-2'
$accountId = aws sts get-caller-identity --profile stockflow-project --query Account --output text
if ($LASTEXITCODE -ne 0 -or $accountId -notmatch '^\d{12}$') {
  throw 'AWS account lookup failed.'
}

$instanceArns = foreach ($name in 'stockflow-server-1', 'stockflow-server-2') {
  $ids = aws ec2 describe-instances --profile stockflow-project --region $region `
    --filters "Name=tag:Name,Values=$name" 'Name=instance-state-name,Values=running' `
    --query 'Reservations[].Instances[].InstanceId' --output text
  if ($LASTEXITCODE -ne 0 -or "$ids" -notmatch '^i-[0-9a-f]+$') { throw "Expected one running instance for $name." }
  "arn:aws:ec2:${region}:${accountId}:instance/$ids"
}

$ssmPolicy = @{
  Version = '2012-10-17'
  Statement = @(
    @{
      Sid = 'RunCommandOnDemoEc2'
      Effect = 'Allow'
      Action = 'ssm:SendCommand'
      Resource = @(
        "arn:aws:ssm:${region}::document/AWS-RunShellScript"
        $instanceArns
      )
    }
    @{
      Sid = 'ReadCommandResultInSydney'
      Effect = 'Allow'
      Action = 'ssm:GetCommandInvocation'
      Resource = '*'
      Condition = @{ StringEquals = @{ 'aws:RequestedRegion' = $region } }
    }
  )
}

$policyFile = [IO.Path]::GetTempFileName()
try {
  $ssmPolicy | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $policyFile -Encoding ascii
  aws iam put-role-policy --profile stockflow-project --role-name stockflow-demo-github-deploy `
    --policy-name StockFlowDemoSsm --policy-document "file://$policyFile"
  if ($LASTEXITCODE -ne 0) { throw 'GitHub deployment SSM policy update failed.' }
} finally {
  Remove-Item -LiteralPath $policyFile
}

aws iam get-role-policy --profile stockflow-project --role-name stockflow-demo-github-deploy `
  --policy-name StockFlowDemoSsm `
  --query '{Policy:PolicyName,Statements:PolicyDocument.Statement[].Sid}' --output json
```

사용자 제공 CLI 출력에서 `StockFlowDemoSsm`, `RunCommandOnDemoEc2`, `ReadCommandResultInSydney`를 확인했다. 워크플로에서의 명령 전달은 검증 대기다.

## 09. GitHub Actions 저장소 시크릿 등록

GitHub의 `heebaek200/stockflow`에서 **Settings → Secrets and variables → Actions → Secrets → New repository secret**을 열고 아래 값을 등록한다. [GitHub 저장소 시크릿 등록](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets#creating-secrets-for-a-repository)

| 이름 | 입력값 |
|---|---|
| `DEMO_AWS_ROLE_ARN` | 06단계에서 만든 `stockflow-demo-github-deploy`의 전체 IAM 역할 ARN |
| `DEMO_EC2_INSTANCE_ID` | 시드니의 EC2 콘솔에 표시되는 `stockflow-server-1`의 인스턴스 ID |
| `DEMO_EC2_B_INSTANCE_ID` | `stockflow-server-2`의 인스턴스 ID |
| `DEMO_HTTPS_ORIGIN` | 기존 시연 주소의 `https://`와 호스트. `/login` 같은 경로와 끝 슬래시는 제외 |

IAM 역할 ARN은 로컬에서 다음 명령으로 조회한다.

```powershell
aws iam get-role --profile stockflow-project --role-name stockflow-demo-github-deploy `
  --query 'Role.Arn' --output text
```

최초 배포 당시 **Repository secrets** 목록에서 A 배포에 필요한 세 이름을 확인했다. B는 [#85의 인스턴스 등록 절차](issue-85-aws-two-app-servers.md#17-1-b-인스턴스-등록)를 따른다. [최초 배포 시크릿 목록](../qa/infrastructure/issue-84/step-09-github-actions-secrets.png)

## 10. 배포 대상 경로 확인

기존 EC2 SSH 터미널에서 Compose 설정, 환경 파일, TLS 신뢰 저장소와 Nginx가 제공하는 프런트엔드의 배치 경로를 확인한다. 파일 내용은 출력하지 않는다.

```bash
sudo bash -c '
  for path in /home/ubuntu/stockflow-demo/{compose.yaml,.env,backend.env,tls/rds.p12} /var/www/stockflow/index.html; do
    if [ -r "$path" ]; then printf "OK %s\n" "$path"; else printf "MISSING %s\n" "$path"; fi
  done
  stat -c "Frontend root: %F" /var/www/stockflow
'
```

`compose.yaml`, `backend.env`, `tls/rds.p12`, `/var/www/stockflow/index.html`은 읽을 수 있고, `/var/www/stockflow`는 디렉터리임을 확인했다. `.env`만 `MISSING`으로 출력됐다. 이 검사는 파일의 읽기 가능 여부를 확인하므로 Compose에서 이미지가 어디서 지정되는지는 후속 조회로 확인한다.

### 10-1. Compose 이미지 설정 확인

기존 EC2 SSH 터미널에서 조회한다. Compose 파일 내용과 환경 변수 값은 출력하지 않는다.

```bash
cd ~/stockflow-demo && (
  set -o pipefail
  if sudo grep -qE '^[[:space:]]*image:.*\$\{DEMO_IMAGE([}:?+-])' compose.yaml; then
    printf '%s\n' 'DEMO_IMAGE: used in image field'
  else
    printf '%s\n' 'DEMO_IMAGE: absent from image fields'
  fi
  sudo docker compose config --images | sed -E 's|^[0-9]{12}\.dkr\.ecr\.[a-z0-9-]+\.amazonaws\.com/||'
)
```

실서버의 Compose 이미지 필드에서 `DEMO_IMAGE` 참조가 없었고 `redis:7.4-alpine`과 기존 `preview-3` 태그가 정상 해석됐다. #83 재현 예제와 실서버의 차이를 확인했으므로, 자동 배포는 별도 Compose 입력으로 `backend.image`만 지정한다.

### 10-2. 이미지 덮어쓰기를 미리 확인

기존 EC2 SSH 터미널에서 두 번째 Compose 입력을 표준 입력으로 전달하고, 합쳐진 설정의 이미지 이름을 조회한다. 검사용 이미지 주소는 설정 해석에만 사용한다. [Docker Compose 설정 병합](https://docs.docker.com/compose/how-tos/multiple-compose-files/merge/)

```bash
cd ~/stockflow-demo && (
  set -o pipefail
  printf 'services:\n  backend:\n    image: stockflow-check.invalid/stockflow-demo:compose-probe\n' |
    sudo docker compose -f compose.yaml -f - config --images backend
)
```

로컬 예제와 실서버 모두 검사용 백엔드 이미지가 해석됐다. 실서버 출력에는 기존 `preview-3` 태그가 없었다.

## 11. 기존 이미지에서 시연 DB의 PortOne 검증 확인

기존 EC2 SSH 세션에서 현재 로컬 이미지와 앱 계정으로 `verify`를 실행한다. 기존 백엔드는 그대로 두고 일회용 컨테이너만 사용한다. 이 명령으로 PortOne 제약과 확장 상태를 검증한다. [DB 설계서의 DB 환경과 스키마 관리](../database-design.md)

```bash
cd ~/stockflow-demo &&
  sudo docker compose run --rm --no-deps --pull never -T --entrypoint java backend \
    -Dloader.main=com.stockflow.stockflow._core.config.PortOneSchema \
    -cp /app/app.jar org.springframework.boot.loader.launch.PropertiesLauncher verify
```

사용자 제공 터미널 출력에서 `PortOne schema phase completed: verify`를 확인했다. 기존 앱 계정으로 시연 DB의 PortOne 스키마를 읽어 검증했다.

<a id="https-baseline"></a>

## 12. 배포 전 공개 HTTPS 확인

로컬 PowerShell에서 기존 시연 주소에 공개 HTTPS로 접속해 `/login`은 `200`, 미인증 `/api/auth/me`는 `401`을 반환하는지 확인한다. TLS 인증서 검증을 사용한다. 주소 입력줄을 제외한 결과를 `step-12-demo-https-baseline.png` 또는 텍스트로 남긴다.

```powershell
$origin = (Read-Host 'Demo HTTPS origin').TrimEnd('/')
curl.exe -sS -o NUL -w '/login %{http_code}\n' "$origin/login"
curl.exe -sS -o NUL -w '/api/auth/me %{http_code}\n' "$origin/api/auth/me"
```

공개 HTTPS에서 `/login 200`, 미인증 `/api/auth/me 401`을 확인했다. 시연 주소를 마스킹한 증빙을 연결했다. [배포 전 HTTPS 기준 응답](../qa/infrastructure/issue-84/step-12-demo-https-baseline.png)

<a id="deploy-and-recover"></a>

## 13. 배포와 복구 검증

1. [운영 매뉴얼](aws-demo-operations.md)에 따라 EC2·RDS를 시작하고 SSM의 `Online`과 12단계의 공개 HTTPS 응답을 확인한다. 이미 진행 중인 배포가 있으면 완료될 때까지 기다린다.
2. **Actions → Foundation CI**에서 `main`의 `push` 실행을 열고 `backend`, `frontend`가 모두 통과한 커밋의 전체 40자리 SHA를 복사한다. `541fb2a63569fc4c1b1dd274b68195de44ff0090`은 01단계에서 확인한 첫 배포 후보다. 현재 시연 DB와 호환되는 커밋을 선택한다.
3. 워크플로가 `main`에 병합됐으면 **Actions → Demo deployment → Run workflow**에서 브랜치 `main`, `commit`에 전체 SHA, `mode`에 `deploy`를 지정한다. [GitHub Actions 수동 실행](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manually-run-a-workflow)
4. 실행이 성공하면 Summary에서 CI 실행, 빌드 산출물과 체크섬, ECR 태그·다이제스트, 서버와 공개 HTTPS 결과를 확인한다. 실행 URL, 후보 SHA, `/login 200`, `/api/auth/me 401`이 보이는 증빙을 기록한다.

### 배포 검증 및 추적 기준

- 서비스 전환 전 후보 백엔드를 `demo` 프로파일로 기동해 Hibernate, 공통 제약, PortOne 스키마를 확인한다. 시연 Redis는 `docker compose exec -T redis redis-cli PING`의 `PONG`으로 확인한다. Redis의 앱 세션 동작은 로그인 검증에 포함한다.
- EC2와 GitHub Runner에서 `/login`의 `200`, 미인증 `/api/auth/me`의 `401`을 확인한다. 제공된 `index.html`이 직접 참조하는 동일 출처의 JS·CSS는 각각 `200`과 해당 리소스의 `Content-Type`이 필요하다. 누락된 리소스와 `200 text/html` fallback은 실패로 처리한다. 검증에는 두 환경에 설치된 `curl`과 `python3`를 사용한다.
- Runner의 공개 HTTPS 검사는 최초 1회와 재시도 2회까지 실행한다. 최종 실패 시 Actions를 실패 처리하고, EC2의 전환 결과와 수동 복구 필요 여부, 복구 디렉터리와 [복구 절차](#manual-recovery)를 Summary에 남긴다. 공개 HTTPS 검사 실패 후의 복구는 운영자가 수행한다.
- 배포 대상 SHA와 발급된 SSM Command ID는 Actions 로그와 Summary에 남긴다. 조회한 `Status`, `StatusDetails`, `ResponseCode`와 서버가 보고한 실패 단계, 로그 및 복구 디렉터리 경로를 기록한다. 조회 실패나 대기 시간 초과 시에는 Command ID와 마지막으로 확인한 상태 및 조회 실패 원인을 기록한다. 원문 stderr와 앱 로그는 EC2에 보관한다.
- 시연 계정 로그인과 인증 후 API 검증은 메일 연동 이후 후속 이슈에서 진행한다. [#89](https://github.com/heebaek200/stockflow/issues/89)

| 배포 결과 | 운영자 조치 |
|---|---|
| B 전환 전 실패 | 두 서버 모두 기존 버전을 유지한다. |
| B 교체 실패 | B 자체 복구 결과인 `B apply: restored`를 확인한다. |
| B 전환 후 A 명령 거절·미전달 확인, A 전환 전 실패 또는 A 롤백 완료 | Summary의 `B restore: restored`를 확인한다. B 복구가 실패하면 아래 수동 복구를 따른다. |
| EC2 전환 완료 후 공개 검사 최종 실패 | 신규 버전이 적용된 상태로 기록한다. 원인을 확인하고 복구가 필요하면 기존 수동 복구 절차를 실행한다. |
| 복구 실패 또는 SSM 결과 미확인 | 서버 상태를 미확인으로 기록한다. Run Command와 EC2에서 실제 버전을 확인한 뒤 복구 여부를 결정한다. |

<a id="manual-recovery"></a>

### 실패 확인 및 복구

- 새 백엔드는 기존 앱과 다른 루프백 포트에서 `demo` 프로파일로 먼저 기동한다. 스키마 검사 또는 기동이 실패하면 서비스 전환 전에 중단한다. 스키마 변경은 배포 워크플로 밖에서 승인된 절차로 적용한다.
- 시연 환경을 사용하는 팀원이 없을 때 호환되는 다른 백엔드 이미지를 만드는 CI 통과 커밋으로 `test-rollback` 모드를 실행한다. 이 모드는 A의 백엔드와 프런트엔드 전환 직후 의도한 실패를 발생시킨다. Actions 실행은 실패로 남고, Summary에서 A의 `Rollback verified on EC2`, B의 `B restore: restored`와 공개 HTTPS 검증 성공을 확인한다.
- 실패한 실행의 **Deploy and check the demo environment**에서 대상 서버와 실패 단계를 확인한다. A는 Summary에 표시된 복구 디렉터리의 `deploy.log`와 `sudo docker compose --project-directory /home/ubuntu/stockflow-demo logs --tail 120 backend`로 확인한다. B는 [두 서버 배포 결과와 로그](issue-85-aws-two-app-servers.md#17-3-배포-실행)를 따른다. RDS 주소와 연결 설정은 외부 증빙에서 제외한다.

#### 수동 복구

Actions와 해당 Run Command가 모두 종료된 뒤 진행한다. SSM 응답이 끊겼다면 명령 ID로 실행 결과를 먼저 확인한다. **복구 기준은 실패한 배포 직전 A·B의 공통 다이제스트**다. 해당 실행의 Summary에서 `A running backend`와 `B running backend`가 일치했던 값을 사용한다. 불일치로 중단된 재시도에는 복구 파일이 없다.

**A 복구.** A가 전환되지 않았거나 이미 복구됐다면 아래 복원 명령은 건너뛴다. A도 되돌릴 때는 해당 실행의 Summary에 표시된 `/var/www/.stockflow-release.…` 경로를 입력한다. `previous-frontend`가 남아 있으면 기존 프런트엔드도 복원한다.

```bash
read -r -p 'Recovery directory from the failed run: ' recovery_dir &&
sudo flock -n /var/lock/stockflow-demo-deploy.lock bash -s -- "$recovery_dir" <<'BASH'
set -euo pipefail
recovery_dir=$1
[[ "$recovery_dir" =~ ^/var/www/\.stockflow-release\.[A-Za-z0-9]{6}$ ]]
test -r "$recovery_dir/previous-backend.yaml"
cd /home/ubuntu/stockflow-demo
docker compose -f compose.yaml -f "$recovery_dir/previous-backend.yaml" \
  up -d --no-deps --pull never backend
if [[ -d "$recovery_dir/previous-frontend" ]]; then
  if [[ -d /var/www/stockflow ]]; then
    backup_dir=$(mktemp -d /var/www/.stockflow-manual-backup.XXXXXX)
    mv -T /var/www/stockflow "$backup_dir/frontend"
    if ! mv -T "$recovery_dir/previous-frontend" /var/www/stockflow; then
      mv -T "$backup_dir/frontend" /var/www/stockflow
      exit 1
    fi
  else
    mv -T "$recovery_dir/previous-frontend" /var/www/stockflow
  fi
fi
BASH
```

**A 실행 이미지 확인.** A에서 출력한 다이제스트가 복구 기준과 일치해야 한다.

```bash
sudo bash -eu <<'BASH'
cd /home/ubuntu/stockflow-demo
image=$(docker inspect --format '{{.Config.Image}}' "$(docker compose ps -q backend)")
[[ "$image" =~ @(sha256:[0-9a-f]{64})$ ]]
printf 'A %s\n' "${BASH_REMATCH[1]}"
BASH
```

**B 복구.** B의 SSM 셸에서 같은 실행의 `B apply log` 경로 중 `.release-` 뒤의 `실행ID-시도번호`와 A에서 확인한 `sha256:…`를 입력한다. B의 이전 이미지가 A와 다르거나 현재 컨테이너가 해당 실행과 무관하면 변경을 중단한다.

```bash
read -r -p 'B release (run ID-attempt): ' release &&
read -r -p 'Restored A digest (sha256:...): ' digest &&
sudo flock -n /var/lock/stockflow-demo-deploy.lock bash -s -- "$release" "$digest" <<'BASH'
set -euo pipefail
umask 077
[[ "$1" =~ ^[0-9]+-[0-9]+$ && "$2" =~ ^sha256:[0-9a-f]{64}$ ]]
cd /etc/stockflow/backend-b
state=".release-$1"
previous=$(cat "$state/previous")
target=$(cat "$state/target")
[[ "$previous" =~ ^[0-9]{12}\.dkr\.ecr\.ap-southeast-2\.amazonaws\.com/stockflow-demo@sha256:[0-9a-f]{64}$ ]]
[[ "${previous##*@}" == "$2" ]] || { echo 'A와 B의 복구 대상이 다릅니다.'; exit 1; }
id=$(docker compose ps -aq backend)
if [[ -n "$id" ]]; then
  current=$(docker inspect --format '{{.Config.Image}}' "$id")
  [[ "$current" == "$target" || "$current" == "$previous" ]] || { echo '다른 배포의 이미지입니다.'; exit 1; }
fi
printf 'services:\n  backend:\n    image: "%s"\n' "$previous" > "$state/override.tmp"
mv -f "$state/override.tmp" compose.override.yaml
docker compose up -d --no-deps --pull never backend
for attempt in {1..45}; do
  if [[ $(curl -s -o /dev/null -w '%{http_code}' --max-time 2 http://127.0.0.1:8080/api/auth/me) == 401 ]]; then
    image=$(docker inspect --format '{{.Config.Image}}' "$(docker compose ps -q backend)")
    [[ "$image" == "$previous" ]]
    printf 'B %s\n' "${image##*@}"
    exit 0
  fi
  sleep 2
done
echo 'B 기동 확인 실패'
exit 1
BASH
```

A와 B의 출력 다이제스트가 같고 12단계 공개 HTTPS 검사에서 `/login 200`, `/api/auth/me 401`을 확인하면 복구 완료다.

<a id="recreate-backend"></a>

### 백엔드 컨테이너 재생성

백엔드 컨테이너가 삭제됐으면 현재 의도한 버전부터 확인한다. 마지막 정상 `deploy` 이후 복구한 이력이 없으면 그 실행의 Summary에 나온 복구 디렉터리의 `backend.yaml`을 사용한다. 이후 이전 버전으로 수동 복구했으면 그때 사용한 `previous-backend.yaml`을 사용한다. #84 실행 전에 삭제됐다면 [#83 최초 배포 기록](issue-83-aws-demo-first-deploy.md)의 기존 이미지 설정을 확인한다.

```bash
read -r -p 'Compose image override from the confirmed deployment: ' image_override
cd ~/stockflow-demo && sudo test -r "$image_override" &&
  sudo docker compose -f compose.yaml -f "$image_override" up -d --no-deps --pull never backend
```

이미지가 로컬에 없으면 [#83의 ECR 로그인·다운로드 절차](issue-83-aws-demo-first-deploy.md)를 따라 위 설정의 이미지를 내려받는다. 12단계를 다시 실행한다.

### 후속 구현 검증 결과

| 환경 | 확인 결과 |
|---|---|
| 로컬 검사 | `actionlint`, Bash 구문 및 `git diff --check` 통과 |
| 모의 배포 | 정상 전환, CI·스키마 실패 시 전환 차단, 정적 리소스 누락·HTML fallback 거절, 전환 후 정적 리소스 실패 및 `test-rollback`에서 이전 백엔드·프런트엔드 복구 |
| 모의 공개 HTTPS·SSM | 일시 실패 후 재시도 성공, 최종 실패 시 전환·복구 상태별 안내, SSM 제출·실행·조회 실패와 원격·조회 타임아웃 추적. 모의 오류 원문·응답 본문·인스턴스 ID가 Actions 출력에 포함되지 않음을 확인 |
| 실제 AWS | GitHub Actions 역할 인수, ECR 업로드, 정상 배포와 복구를 14단계에서 검증했다. 인증 후 수동 검증은 #89 이후로 이관했다. |

## 14. #113 병합 후 실환경 검증

| 확인 항목 | 결과 |
|---|---|
| PR 병합 | [#113](https://github.com/heebaek200/stockflow/pull/113) `b4c2803` 병합 확인. [#84](https://github.com/heebaek200/stockflow/issues/84)는 열린 상태 |
| 시연 환경 준비 | 운영자 확인 완료 |
| V004 적용 전 RDS 스냅샷 | `stockflow-demo-before-v004` · 2026-12-08 10:43 KST · `Available` 확인. [VPC ID 마스킹 증빙](../qa/infrastructure/issue-84/step-13-rds-snapshot-before-v004.png) |
| 첫 배포 후보 | `15d9c6ec0bfc5933a664cc1f2957aa4dae3d9aff` · [#110](https://github.com/heebaek200/stockflow/pull/110) 포함 · [Foundation CI 성공](https://github.com/heebaek200/stockflow/actions/runs/47954284777) |

### 14-1. 시연 DB의 V004 적용 여부 조회

EC2 SSH 터미널에서 CA 파일이 읽히는지 `ls -l ~/stockflow-demo/tls/rds-ca.pem`과 `test -r ~/stockflow-demo/tls/rds-ca.pem`으로 확인한다. CA 파일이 없거나 읽을 수 없으면 시드니 리전 번들을 임시 파일에 내려받아 시연 DB에 접속한다. 관리자 비밀번호는 MySQL 프롬프트에 입력한다. [AWS RDS CA 번들](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/UsingWithRDS.SSL.html#UsingWithRDS.SSL.Certificates)

```bash
(
  set -e
  ca_file=$(mktemp)
  trap 'rm -f -- "$ca_file"' EXIT
  curl -fsSL https://truststore.pki.rds.amazonaws.com/ap-southeast-2/ap-southeast-2-bundle.pem -o "$ca_file"
  chmod 0644 "$ca_file"
  read -r -p 'RDS endpoint: ' rds_host
  sudo docker run --rm -it \
    --mount "type=bind,source=$ca_file,target=/rds-ca.pem,readonly" \
    --entrypoint mysql mysql:8.4 -h "$rds_host" -P 3306 -u admin -p \
    --ssl-mode=VERIFY_IDENTITY --ssl-ca=/rds-ca.pem --database=stockflow
)
```

MySQL 프롬프트에서 아래 읽기 전용 SQL을 실행한다.

```sql
SELECT DATABASE() AS active_database;
SHOW TABLES LIKE 'staff';
SELECT COLUMN_TYPE
     , IS_NULLABLE
     , COLUMN_DEFAULT
  FROM INFORMATION_SCHEMA.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE()
   AND TABLE_NAME = 'staff'
   AND COLUMN_NAME = 'auth_version';
```

`stockflow` DB와 `staff` 테이블을 확인했다. `auth_version` 조회는 `Empty set`으로 반환되어 V004 적용 대상이다. 기록은 운영자가 제공한 SQL 출력에 근거한다.

### 14-2. V004 적용과 컬럼 검증

같은 MySQL 관리자 세션에서 [병합된 V004 SQL](https://github.com/heebaek200/stockflow/blob/15d9c6ec0bfc5933a664cc1f2957aa4dae3d9aff/src/main/resources/db/migration/V004__staff_auth_version.sql)을 한 번 실행한다.

```sql
ALTER TABLE staff
  ADD COLUMN auth_version BIGINT NOT NULL DEFAULT 0;
```

캡처에서 `Query OK`, 경고 0건, 재조회 결과 `bigint` / `NO` / `0`을 확인했다. [V004 적용 및 컬럼 검증](../qa/infrastructure/issue-84/step-14-v004-applied.png)

### 14-3. `test-rollback`으로 이전 버전 복구 검증

시연 이용자가 없는 시간에 [Demo deployment](https://github.com/heebaek200/stockflow/actions/workflows/demo-deploy.yml)의 **Run workflow**에서 브랜치 `main`, `commit`에 `15d9c6ec0bfc5933a664cc1f2957aa4dae3d9aff`, `mode`에 `test-rollback`을 선택해 실행한다.

| 확인 항목 | 결과 |
|---|---|
| 시험 실행 | [Demo deployment #1](https://github.com/heebaek200/stockflow/actions/runs/47968412661), 2026-12-08. [실행 요약 증빙](../qa/infrastructure/issue-84/step-15-test-rollback-summary.png) |
| 빌드 및 전달 | Foundation CI, 산출물 빌드, OIDC·SSM 연결, ECR 업로드 성공 |
| 의도적 실패와 복구 | `controlled-rollback-test`, SSM `Failed` / 응답 코드 `1`, `Rollback verified on EC2` 확인 |
| 복구 후 공개 HTTPS | 첫 검사에서 `/login 200`, 미인증 `/api/auth/me 401`, JS·CSS `200` 확인. [배포 잡 로그](https://github.com/heebaek200/stockflow/actions/runs/47968412661/job/147148680362) |

### 14-4. 복구된 백엔드 이미지 대조

EC2에서 현재 실행 중인 백엔드의 태그와 다이제스트를 02단계의 `preview-3` 기록과 대조한다. V004는 유지한다. 아래 명령은 컨테이너와 이미지 정보를 조회한다.

```bash
cd ~/stockflow-demo && (
  set -euo pipefail
  backend_id=$(sudo docker compose ps -q backend)
  sudo docker inspect --format '{{.State.Status}} {{.Config.Image}}' "$backend_id" | sed 's| .*/| |'
  image_id=$(sudo docker inspect --format '{{.Image}}' "$backend_id")
  sudo docker image inspect --format '{{range .RepoDigests}}{{println .}}{{end}}' "$image_id" | sed 's/.*@//'
)
```

운영자가 제공한 출력에서 백엔드가 `running`이고 `preview-3` 태그와 02단계에 기록한 전체 다이제스트가 일치함을 확인했다.

### 14-5. 정상 배포 실행

[Demo deployment](https://github.com/heebaek200/stockflow/actions/workflows/demo-deploy.yml)의 **Run workflow**에서 `main`, `commit`에 `15d9c6ec0bfc5933a664cc1f2957aa4dae3d9aff`, `mode`에 `deploy`를 선택해 새 실행을 시작한다.

| 확인 항목 | 결과 |
|---|---|
| 정상 배포 | [Demo deployment #2](https://github.com/heebaek200/stockflow/actions/runs/47969359205), 2026-12-08, 전체 잡 성공 |
| 백엔드 ECR 다이제스트 | `sha256:6177e88afb09dedc541a94648f6341d5e3f4464905f00a44035a71044406c0c0` |
| 프런트엔드 ECR 다이제스트 | `sha256:b24c229d28a4b3a8e20d5d8f4c29b4881472087de8d886d92ca2003df1d237fa` |
| EC2·공개 HTTPS | SSM `Success` / 응답 코드 `0`. 첫 공개 검사에서 `/login 200`, 미인증 `/api/auth/me 401`, JS·CSS `200` 확인 |
| 검증 증빙 | Actions 실행 결과와 서버 로그. 로그인 화면 캡처는 공개 IP가 표시되어 저장소 증빙에서 제외했다. |

### 14-6. 인증 후 수동 확인 이관

시연 계정 로그인, 인증된 `GET /api/auth/me`와 업무 조회는 [#89](https://github.com/heebaek200/stockflow/issues/89)의 메일 연동 이후로 이관했다. 배포 커밋 `15d9c6e`에서는 `GET /api/stores`로 점포 목록을 조회할 수 있다. 품목 재고 조회는 해당 기능이 배포된 버전에서 확인한다.

## 트러블슈팅

### MySQL 클라이언트 실행 전 SSH 프롬프트로 복귀

- **증상** · `cd ~/stockflow-demo && test -r tls/rds-ca.pem && …` 실행 후 RDS 엔드포인트 입력 없이 SSH 프롬프트로 복귀했다.
- **추정 원인** · `cd`는 성공했다. `test -r`은 읽을 수 없는 경로에서 메시지 없이 실패하며, `&&` 뒤의 명령은 실행되지 않는다. CA 파일 상태는 재조회 대기다.
- **조치 및 재검증** · AWS 시드니 CA 번들을 임시로 쓰는 접속 절차를 안내했다. 이후 MySQL 프롬프트에서 대상 DB·테이블·컬럼 조회 성공을 확인했다.

### Fleet Manager에 관리형 노드가 표시되지 않음

- **증상과 근거** · Fleet Manager의 관리형 노드가 0개로 표시됐다. 위 03단계 캡처 참조.
- **원인** · SSM 등록에 필요한 `ssm:UpdateInstanceInformation`이 EC2 역할에서 거부됐다. 에이전트 실행, EC2 역할 자격 증명 확보, SSM 엔드포인트 연결은 정상으로 확인됐다.
- **조치 및 재검증** · EC2 역할에 SSM 정책을 추가하고 기존 ECR 다운로드 정책이 유지됨을 확인했다. Fleet Manager에서 대상 EC2의 `Online`을 확인했다.

### IAM 콘솔에서 역할 권한을 열 수 없음

- **증상과 근거** · EC2에서 역할 이름을 눌렀을 때 IAM 콘솔에 고급 기능 활성화 안내가 표시됐다. 위 03-2단계 캡처 참조.
- **CLI 재검증** · `default` 프로필의 두 조회가 `AccessDenied`로 끝났다. 현재 사용자의 조회 권한 부족은 확인됐으며, 대상 EC2 역할의 SSM 권한 유무는 미확인이다.
- **해결** · `aws login`으로 별도 `stockflow-project` 프로필을 만들고 기존 AWS 프로젝트를 선택한 뒤 관리형 정책을 조회했다.
