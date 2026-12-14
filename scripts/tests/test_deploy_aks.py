# Tests for scripts/deploy_aks.py with the Azure CLI replaced by a fake. Run: python -m pytest scripts/tests
import json
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import deploy_aks as d  # noqa: E402


class FakeAz:
    """Stands in for az(). Records each call and answers by the first words."""

    def __init__(self, cluster_exists=False, skus=None, group_tags=None):
        self.calls = []
        self.cluster_exists = cluster_exists
        self.skus = skus if skus is not None else {"Standard_B2s": []}
        self.group_tags = group_tags
        self.deleted = False

    def __call__(self, *args, check=True, parse=True):
        self.calls.append(args)
        head = " ".join(args[:2])
        if head == "account show":
            return {"name": "Free Trial"}
        if head == "webapp list":
            return [{"name": "uf-helpdesk-api-1fe090", "location": "UK South"}]
        if head == "aks show":
            return {"name": d.CLUSTER} if self.cluster_exists else None
        if head == "vm list-skus":
            size = args[args.index("--size") + 1]
            return [{"name": size, "restrictions": self.skus[size]}] if size in self.skus else []
        if head == "provider show":
            return {"registrationState": "Registered"}
        if head == "group show":
            return {"tags": self.group_tags} if self.group_tags is not None else None
        if head == "resource list":
            return [{"type": "Microsoft.ContainerService/managedClusters", "name": d.CLUSTER}]
        if head == "group delete":
            self.deleted = True
            return ""
        if head == "group exists":
            return not self.deleted
        return {}

    def made(self, *words):
        return any(call[:len(words)] == words for call in self.calls)


@pytest.fixture
def fake(monkeypatch, tmp_path):
    f = FakeAz()
    monkeypatch.setattr(d, "az", f)
    monkeypatch.setattr(d, "KEY_FILE", tmp_path / "key.txt")
    monkeypatch.setattr(d, "image_is_public", lambda: True)
    return f


def test_usable_vm_size_skips_restricted_sizes(monkeypatch):
    f = FakeAz(skus={"Standard_B2s": [{"reasonCode": "NotAvailableForSubscription"}], "Standard_B2ps_v2": []})
    monkeypatch.setattr(d, "az", f)
    assert d.usable_vm_size("uksouth") == "Standard_B2ps_v2"


def test_usable_vm_size_returns_none_when_nothing_fits(monkeypatch):
    monkeypatch.setattr(d, "az", FakeAz(skus={}))
    assert d.usable_vm_size("uksouth") is None


def test_up_creates_nothing_when_you_do_not_type_yes(fake, monkeypatch):
    monkeypatch.setattr("builtins.input", lambda _: "no")
    with pytest.raises(SystemExit):
        d.up()
    assert not fake.made("group", "create") and not fake.made("aks", "create")
    assert not d.KEY_FILE.exists()


def test_up_stops_before_asking_if_the_image_is_not_public(fake, monkeypatch):
    monkeypatch.setattr(d, "image_is_public", lambda: False)
    monkeypatch.setattr("builtins.input", lambda _: pytest.fail("should not ask"))
    with pytest.raises(SystemExit):
        d.up()
    assert not fake.made("group", "create")


def test_full_up_creates_cluster_deploys_and_never_prints_the_key(fake, monkeypatch, capsys):
    monkeypatch.setattr("builtins.input", lambda _: "yes")
    seen = []

    def fake_kubectl(command, files=()):
        seen.append(command)
        return 0, "ok"

    monkeypatch.setattr(d, "kubectl", fake_kubectl)
    monkeypatch.setattr(d, "wait_for_address", lambda: "20.0.0.1")
    monkeypatch.setattr(d, "smoke_test", lambda base, key: [("health is UP", True)])
    d.up()
    out = capsys.readouterr().out
    key = d.KEY_FILE.read_text().strip()
    assert len(key) >= 24 and key not in out
    assert fake.made("group", "create") and fake.made("aks", "create")
    create = next(c for c in fake.calls if c[:2] == ("aks", "create"))
    assert "--tier" in create and create[create.index("--tier") + 1] == "free"
    assert "--no-ssh-key" in create
    assert any("rollout status" in c for c in seen)
    assert "http://20.0.0.1" in out


def test_up_on_an_existing_cluster_does_not_create_another(fake, monkeypatch):
    fake.cluster_exists = True
    monkeypatch.setattr("builtins.input", lambda _: "yes")
    monkeypatch.setattr(d, "kubectl", lambda command, files=(): (0, "ok"))
    monkeypatch.setattr(d, "wait_for_address", lambda: "20.0.0.1")
    monkeypatch.setattr(d, "smoke_test", lambda base, key: [("x", True)])
    d.up()
    assert not fake.made("aks", "create")


def test_up_reports_failed_checks_as_a_stop(fake, monkeypatch):
    monkeypatch.setattr("builtins.input", lambda _: "yes")
    monkeypatch.setattr(d, "kubectl", lambda command, files=(): (0, "ok"))
    monkeypatch.setattr(d, "wait_for_address", lambda: "20.0.0.1")
    monkeypatch.setattr(d, "smoke_test", lambda base, key: [("health is UP", False)])
    with pytest.raises(SystemExit):
        d.up()


def test_wait_for_address_returns_the_ip_once_it_appears():
    answers = iter([(0, ""), (0, "<pending>"), (0, "20.1.2.3")])
    assert d.wait_for_address(run=lambda c: next(answers), sleep=lambda s: None) == "20.1.2.3"


def test_wait_for_address_gives_up():
    assert d.wait_for_address(attempts=3, run=lambda c: (0, ""), sleep=lambda s: None) is None


def test_down_deletes_only_after_yes_and_removes_the_key_file(fake, monkeypatch):
    fake.group_tags = {"created-by": "deploy_aks.py"}
    d.KEY_FILE.write_text("k")
    monkeypatch.setattr("builtins.input", lambda _: "yes")
    d.down()
    assert fake.deleted and not d.KEY_FILE.exists()


def test_down_does_nothing_without_yes(fake, monkeypatch):
    fake.group_tags = {"created-by": "deploy_aks.py"}
    monkeypatch.setattr("builtins.input", lambda _: "")
    with pytest.raises(SystemExit):
        d.down()
    assert not fake.deleted


def test_down_refuses_a_group_this_script_did_not_create(fake, monkeypatch):
    fake.group_tags = {}
    monkeypatch.setattr("builtins.input", lambda _: pytest.fail("should not ask"))
    with pytest.raises(SystemExit):
        d.down()
    assert not fake.deleted


def test_down_with_no_group_is_a_no_op(fake):
    fake.group_tags = None
    d.down()
    assert not fake.deleted


def test_kubectl_reads_exit_code_and_logs(monkeypatch):
    monkeypatch.setattr(d, "az", lambda *a, **k: {"exitCode": 0, "logs": " hello \n"})
    assert d.kubectl("kubectl get pods") == (0, "hello")


def test_manifests_use_the_same_image_and_secret_as_the_script():
    text = (d.K8S_FOLDER / "deployment.yaml").read_text()
    assert "ghcr.io/" + d.IMAGE_REPO + ":" + d.IMAGE_TAG in text
    assert "name: helpdesk-api-key" in text and "HELPDESK_APIKEY" in text
    workflow = (d.REPO_ROOT / ".github" / "workflows" / "build-image.yml").read_text()
    assert "ghcr.io/" + d.IMAGE_REPO + ":latest" in workflow
