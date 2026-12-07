export const savePdfWithStorageAccessFramework = async (fileSystem, sourceUri, fileName) => {
  const storage = fileSystem.StorageAccessFramework;
  if (!storage) throw new Error('Android document storage is unavailable.');
  const permission = await storage.requestDirectoryPermissionsAsync();
  if (!permission?.granted || !permission.directoryUri) {
    throw new Error('Choose a folder to save the PDF.');
  }
  const destinationUri = await storage.createFileAsync(
    permission.directoryUri,
    fileName,
    'application/pdf'
  );
  const base64 = await fileSystem.readAsStringAsync(sourceUri, {
    encoding: fileSystem.EncodingType.Base64
  });
  await storage.writeAsStringAsync(destinationUri, base64, {
    encoding: fileSystem.EncodingType.Base64
  });
  return destinationUri;
};
