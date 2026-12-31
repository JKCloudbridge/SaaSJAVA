import { applicationLabelOfObject } from "@/lib/applications/objectRoles";

/**
 * The words for the kinds a link may point to (ADR-0326). Applications of one kind call their objects alike ("Template"
 * in two of them), so a label that appears twice is told apart by its application.
 */
export function targetNames(targets: readonly { object: string; label: string }[]): { object: string; name: string }[] {
  return targets.map(({ object, label }) => {
    const twice = targets.filter((other) => other.label === label).length > 1;
    return { object, name: twice ? `${label} (${applicationLabelOfObject(object) ?? object})` : label };
  });
}
